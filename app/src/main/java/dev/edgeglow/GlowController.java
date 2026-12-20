package dev.edgeglow;

import android.animation.ValueAnimator;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;

import de.robv.android.xposed.XposedBridge;

/**
 * Lives inside system_server. The key hook only posts a tiny message here; everything
 * else (config, window, animation) happens on a private low-priority-cost HandlerThread.
 *
 * Cost model:
 *  - idle: zero (no threads spinning, no window attached, no polling)
 *  - per press: one small overlay window is added, animated for ~0.5 s and removed again
 */
final class GlowController implements Handler.Callback {
    private static final int MSG_INIT = 0;
    private static final int MSG_SHOW = 1;
    private static final long RETRY_MS = 30_000L;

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
    private final ContentResolver resolver;
    private final Uri uri = Uri.parse("content://" + Cfg.AUTHORITY);
    private final DisplayMetrics dm = new DisplayMetrics();

    private volatile boolean dirty = true;
    private long retryAt;
    private Cfg cfg = new Cfg();

    private GlowView view;
    private boolean attached;
    private GlowSpec lastSpec;
    private ValueAnimator anim;
    private boolean errorLogged;

    private final Runnable onFinished = new Runnable() {
        @Override
        public void run() {
            anim = null;
            detach();
        }
    };

    private GlowController(Context context) {
        ctx = context;
        HandlerThread thread = new HandlerThread("EdgeGlow", Process.THREAD_PRIORITY_DISPLAY);
        thread.start();
        handler = new Handler(thread.getLooper(), this);
        wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        resolver = context.getContentResolver();
        handler.sendEmptyMessage(MSG_INIT);
    }

    @Override
    public boolean handleMessage(Message msg) {
        try {
            if (msg.what == MSG_INIT) {
                resolver.registerContentObserver(uri, true, new ContentObserver(handler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        dirty = true;
                    }
                });
            } else if (msg.what == MSG_SHOW) {
                show(msg.arg1);
            }
        } catch (Throwable t) {
            if (!errorLogged) {
                errorLogged = true;
                XposedBridge.log("EdgeGlow: " + t);
                XposedBridge.log(t);
            }
            attached = false; // be safe: next press re-adds the window
        }
        return true;
    }

    private void show(int key) {
        if (dirty && SystemClock.uptimeMillis() >= retryAt) loadConfig();
        final Cfg c = cfg;
        if (c.enabled[key] == 0 || !pm.isInteractive()) return;

        Display display = wm.getDefaultDisplay();
        display.getRealMetrics(dm);
        GlowSpec spec = GlowSpec.compute(c, key, display.getRotation(),
                dm.widthPixels, dm.heightPixels, dm.density);

        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        if (attached && !spec.sameAs(lastSpec)) detach();
        if (view == null) view = new GlowView(ctx);

        view.configure(spec.edge, c.color(ctx), c.inten);
        view.setGlow(0f, 0.6f);
        if (!attached) {
            wm.addView(view, params(spec));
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

    private void loadConfig() {
        dirty = false;
        try {
            Bundle b = ctx.getContentResolver().call(Cfg.AUTHORITY, "get", null, null);
            if (b != null) {
                cfg = Cfg.fromBundle(b);
                return;
            }
        } catch (Throwable t) {
            // module app not installed / storage still locked -> keep defaults, retry later
        }
        dirty = true;
        retryAt = SystemClock.uptimeMillis() + RETRY_MS;
    }

    @SuppressWarnings("deprecation")
    private static WindowManager.LayoutParams params(GlowSpec s) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                s.w, s.h,
                WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = s.x;
        lp.y = s.y;
        lp.windowAnimations = 0;
        lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
        lp.setTitle("EdgeGlow");
        return lp;
    }
}
