package dev.edgeglow;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.os.PowerManager;
import android.os.Process;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;

import java.util.List;

import de.robv.android.xposed.XposedBridge;

/**
 * Lives inside system_server. The key hook only posts a tiny message here; everything
 * else (config, windows, animation) happens on a private HandlerThread.
 *
 * Power key: classic edge glow.
 * Volume keys: classic glow, or (cfg.fx == 1) the ellipse that morphs into the volume panel,
 * or lightning to the panel when it is already on screen. Panel bounds/open state arrive
 * from System UI as signals (see Signal / PanelHook).
 *
 * Cost model: idle = zero. A press adds one small overlay window for ~0.2-0.5 s and removes it.
 */
final class GlowController implements Handler.Callback, ConfigClient.SignalListener {
    private static final int MSG_SHOW = 1;

    private static volatile GlowController instance;

    /** Called from the input thread. Must stay trivial. */
    static void post(Context ctx, int key) {
        GlowController c = instance;
        if (c == null) {
            synchronized (GlowController.class) {
                c = instance;
                if (c == null) {
                    c = new GlowController(ctx);
                    instance = c;
                }
            }
        }
        c.handler.obtainMessage(MSG_SHOW, key, 0).sendToTarget();
    }

    private final Context ctx;
    private final Handler handler;
    private final WindowManager wm;
    private final PowerManager pm;
    private final ConfigClient config;
    private final DisplayMetrics dm = new DisplayMetrics();

    // classic glow
    private GlowView view;
    private boolean attached;
    private GlowSpec lastSpec;
    private ValueAnimator anim;

    // ellipse / lightning
    private FxView fx;
    private boolean fxAttached;
    private Rect fxBox;
    private ValueAnimator morphAnim, boltAnim;

    private boolean errorLogged;

    private final Runnable onFinished = new Runnable() {
        @Override
        public void run() {
            anim = null;
            detach();
        }
    };
    private final Runnable onMorphDone = new Runnable() {
        @Override
        public void run() {
            morphAnim = null;
            detachFxIfIdle();
        }
    };
    private final Runnable onBoltDone = new Runnable() {
        @Override
        public void run() {
            boltAnim = null;
            detachFxIfIdle();
        }
    };

    private GlowController(Context context) {
        ctx = context;
        HandlerThread thread = new HandlerThread("EdgeGlow", Process.THREAD_PRIORITY_DISPLAY);
        thread.start();
        handler = new Handler(thread.getLooper(), this);
        wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        config = new ConfigClient(context, handler, this);
    }

    @Override
    public boolean handleMessage(Message msg) {
        try {
            if (msg.what == MSG_SHOW) show(msg.arg1);
        } catch (Throwable t) {
            if (!errorLogged) {
                errorLogged = true;
                XposedBridge.log("EdgeGlow: " + t);
                XposedBridge.log(t);
            }
            attached = false;   // be safe: next press re-adds the windows
            fxAttached = false;
        }
        return true;
    }

    /** Messages from System UI about the volume panel (runs on our handler thread). */
    @Override
    @SuppressWarnings("deprecation")
    public void onSignal(Uri uri) {
        List<String> seg = uri.getPathSegments();           // ["signal", "panel", "open"]
        if (seg.size() < 3 || !"panel".equals(seg.get(1))) return;
        if ("open".equals(seg.get(2))) {
            Display d = wm.getDefaultDisplay();
            d.getRealMetrics(dm);
            float l = num(uri, "l"), t = num(uri, "t"), r = num(uri, "r"), b = num(uri, "b");
            if (r - l < 4f || b - t < 4f) PanelState.I.setOpenDefault();
            else PanelState.I.setOpen(l, t, r, b, dm.widthPixels, dm.heightPixels);
        } else {
            PanelState.I.setClosed();
        }
    }

    private static float num(Uri u, String k) {
        try {
            return Float.parseFloat(u.getQueryParameter(k));
        } catch (Throwable t) {
            return 0f;
        }
    }

    @SuppressWarnings("deprecation")
    private void show(int key) {
        final Cfg c = config.getNow();
        if (c.enabled[key] == 0 || !pm.isInteractive()) return;

        Display display = wm.getDefaultDisplay();
        display.getRealMetrics(dm);
        int rotation = display.getRotation();

        if (key != Cfg.POWER && c.fx == 1) {
            if (c.panel == 1) {
                try {
                    ctx.getContentResolver().notifyChange(Signal.key(key), null, 0);
                } catch (Throwable ignored) {
                    // System UI just won't know about this press
                }
            }
            if (fxPress(c, key, rotation)) return;
        }
        classic(c, key, rotation);
    }

    // ------------------------------------------------------------ ellipse / lightning

    private boolean fxPress(Cfg c, int key, int rotation) {
        final int sw = dm.widthPixels, sh = dm.heightPixels;
        final PanelState ps = PanelState.I;
        final boolean open = ps.isOpen();
        if (open && c.bolt == 0) return false;          // nothing to connect to: classic glow
        if (!open && morphAnim != null) return true;    // morph already running, let it finish

        final float[] anchor = GlowSpec.anchor(c, key, rotation, sw, sh);
        final int edge = GlowSpec.edgeOf(c, key, rotation);
        final Rect box = fxBoxFor(edge, sw, sh, dm.density);
        prepareFx(box);
        fx.setStyle(isNight(), c.startColor(ctx), c.inten);

        final float ox = box.left, oy = box.top;
        if (open) {
            ps.touch();
            RectF pill = new RectF();
            ps.get(pill, sw, sh, edge);
            pill.offset(-ox, -oy);
            float y1 = pill.top + pill.height() * (key == Cfg.UP ? 0.36f : 0.72f);
            if (boltAnim != null) boltAnim.cancel();
            boltAnim = FxPlayer.bolt(fx, anchor[0] - ox, anchor[1] - oy, pill.centerX(), y1, pill, onBoltDone);
        } else {
            final int fsw = sw, fsh = sh;
            FxPlayer.Target target = new FxPlayer.Target() {
                @Override
                public void get(RectF out) {
                    PanelState.I.get(out, fsw, fsh, edge);
                    out.offset(-ox, -oy);
                }
            };
            morphAnim = FxPlayer.morph(fx, anchor[0] - ox, anchor[1] - oy, edge, target, c.mdur, onMorphDone);
        }
        return true;
    }

    /** Strip along the button's edge (full screen for landscape top/bottom edges). */
    private static Rect fxBoxFor(int edge, int sw, int sh, float density) {
        int depth = Math.round(240f * density);
        switch (edge) {
            case GlowView.RIGHT: return new Rect(Math.max(0, sw - depth), 0, sw, sh);
            case GlowView.LEFT:  return new Rect(0, 0, Math.min(sw, depth), sh);
            default:             return new Rect(0, 0, sw, sh);
        }
    }

    private void prepareFx(Rect box) {
        if (fxAttached && !box.equals(fxBox)) detachFx();
        if (fx == null) fx = new FxView(ctx);
        if (!fxAttached) {
            wm.addView(fx, params(box.left, box.top, box.width(), box.height(), "EdgeGlowFx"));
            fxAttached = true;
            fxBox = new Rect(box);
        }
    }

    private void detachFxIfIdle() {
        if (morphAnim == null && boltAnim == null) detachFx();
    }

    private void detachFx() {
        if (!fxAttached) return;
        fxAttached = false;
        fxBox = null;
        try {
            wm.removeViewImmediate(fx);
        } catch (Throwable ignored) {
            // already gone
        }
    }

    private boolean isNight() {
        return (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ classic glow

    private void classic(Cfg c, int key, int rotation) {
        GlowSpec spec = GlowSpec.compute(c, key, rotation, dm.widthPixels, dm.heightPixels, dm.density);

        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        if (attached && !spec.sameAs(lastSpec)) detach();
        if (view == null) view = new GlowView(ctx);

        view.configure(spec.edge, c.startColor(ctx), c.endColor(ctx), c.inten, c.hot != 0);
        view.setGlow(0f, 0.6f);
        if (!attached) {
            wm.addView(view, params(spec.x, spec.y, spec.w, spec.h, "EdgeGlow"));
            attached = true;
            lastSpec = spec;
        }
        anim = GlowAnim.start(view, c.decay, onFinished);
    }

    private void detach() {
        if (!attached) return;
        attached = false;
        lastSpec = null;
        try {
            wm.removeViewImmediate(view);
        } catch (Throwable ignored) {
            // already gone
        }
    }

    @SuppressWarnings("deprecation")
    private static WindowManager.LayoutParams params(int x, int y, int w, int h, String title) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = x;
        lp.y = y;
        lp.windowAnimations = 0;
        lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
        lp.setTitle(title);
        return lp;
    }
}
