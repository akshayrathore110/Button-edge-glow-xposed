package dev.edgeglow;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Application;
import android.app.Dialog;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Runs inside com.android.systemui and looks after the real system volume panel. It never
 * replaces or re-implements the panel.
 *
 * cfg.fx == 1 (ellipse + lightning, drawn by system_server):
 *   - measures the panel pill and tells system_server where it is (and when it closes)
 *   - hides the real panel briefly and fades it in as the ellipse finishes morphing into it
 * cfg.fx == 0 (classic):
 *   - the v2 scale/fade out of the button's edge position
 *
 * Detection: dialog class/title contains "volume", or the view tree has the SystemUI
 * "volume_dialog" view. Every distinct dialog and the volume panel's view tree are logged once,
 * so a different ROM layout can be identified from the Vector/LSPosed log.
 */
final class PanelHook {
    private static final String SYSTEMUI = "com.android.systemui";
    private static final ThreadLocal<Boolean> WAS_SHOWING = new ThreadLocal<>();
    private static final Set<String> SEEN = new HashSet<>();
    private static final Map<Dialog, Boolean> VOLUME =
            Collections.synchronizedMap(new WeakHashMap<Dialog, Boolean>());

    private static volatile ConfigClient client;
    private static volatile long lastKeyAt;
    private static boolean dumped;

    private PanelHook() {}

    static void install() {
        try {
            // Start listening for key signals as soon as System UI's Application exists.
            XposedHelpers.findAndHookMethod(Instrumentation.class, "callApplicationOnCreate",
                    Application.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                Application app = (Application) param.args[0];
                                if (SYSTEMUI.equals(app.getPackageName())) client(app);
                            } catch (Throwable ignored) {
                                // lazily created on the first dialog instead
                            }
                        }
                    });
        } catch (Throwable t) {
            XposedBridge.log("EdgeGlow: early init hook failed: " + t);
        }
        try {
            XposedHelpers.findAndHookMethod(Dialog.class, "show", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        WAS_SHOWING.set(((Dialog) param.thisObject).isShowing());
                    } catch (Throwable t) {
                        WAS_SHOWING.set(Boolean.TRUE);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        onShown((Dialog) param.thisObject);
                    } catch (Throwable t) {
                        XposedBridge.log("EdgeGlow: panel hook error: " + t);
                    }
                }
            });
            XC_MethodHook closed = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Dialog d = (Dialog) param.thisObject;
                        if (VOLUME.containsKey(d)) send(d.getContext(), Signal.panelClosed());
                    } catch (Throwable ignored) {
                        // not important
                    }
                }
            };
            XposedHelpers.findAndHookMethod(Dialog.class, "dismiss", closed);
            XposedHelpers.findAndHookMethod(Dialog.class, "hide", closed);
            XposedBridge.log("EdgeGlow: hooked Dialog.show/dismiss/hide in SystemUI");
        } catch (Throwable t) {
            XposedBridge.log("EdgeGlow: SystemUI hook failed: " + t);
        }
    }

    private static ConfigClient client(Context ctx) {
        ConfigClient c = client;
        if (c == null) {
            synchronized (PanelHook.class) {
                c = client;
                if (c == null) {
                    HandlerThread t = new HandlerThread("EdgeGlowCfg", Process.THREAD_PRIORITY_BACKGROUND);
                    t.start();
                    Context app = ctx.getApplicationContext();
                    c = new ConfigClient(app != null ? app : ctx, new Handler(t.getLooper()),
                            new ConfigClient.SignalListener() {
                                @Override
                                public void onSignal(Uri u) {
                                    List<String> seg = u.getPathSegments();   // ["signal", "key", "0"]
                                    if (seg.size() >= 3 && "key".equals(seg.get(1))) {
                                        lastKeyAt = SystemClock.uptimeMillis();
                                    }
                                }
                            });
                    client = c;
                }
            }
        }
        return c;
    }

    /** Sends a signal to system_server on the background thread. */
    private static void send(Context ctx, final Uri uri) {
        final ConfigClient cc = client(ctx);
        cc.post(new Runnable() {
            @Override
            public void run() {
                try {
                    cc.context().getContentResolver().notifyChange(uri, null, 0);
                } catch (Throwable ignored) {
                    // system_server just won't know
                }
            }
        });
    }

    private static void onShown(Dialog d) {
        boolean was = Boolean.TRUE.equals(WAS_SHOWING.get());
        WAS_SHOWING.remove();
        if (was || !d.isShowing()) return;      // already open: don't replay anything

        final Dialog dialog = d;
        Window w = d.getWindow();
        if (w == null) return;
        final View decor = w.getDecorView();
        final String cls = d.getClass().getName();
        final CharSequence title = w.getAttributes().getTitle();
        final boolean named = has(cls, "volume") || has(title, "volume");

        final ConfigClient cc = client(d.getContext());
        Cfg c0 = cc.get();
        if (c0.fx == 0 && c0.panel == 0) return;

        // Wait for the first layout so the panel's size/position is known, and apply the start
        // state before the first frame is drawn (no flicker).
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto.isAlive()) vto.removeOnPreDrawListener(this);
                try {
                    if (decor.getWidth() <= 0 || decor.getHeight() <= 0) return true;
                    boolean vol = named || hasVolumeView(decor);
                    log(cls, title, vol);
                    if (!vol) return true;
                    VOLUME.put(dialog, Boolean.TRUE);
                    dumpTree(decor);

                    Cfg c = cc.get();
                    if (c.fx == 1) {
                        report(decor, cc);
                        decor.postDelayed(new Runnable() {          // again once the panel's own entrance settled
                            @Override
                            public void run() {
                                report(decor, cc);
                            }
                        }, 320);
                        long sinceKey = SystemClock.uptimeMillis() - lastKeyAt;
                        if (c.panel == 1 && sinceKey < 600) handover(decor, c.mdur, sinceKey);
                    } else if (c.panel == 1) {
                        grow(decor, c);
                    }
                } catch (Throwable t) {
                    XposedBridge.log("EdgeGlow: panel animation error: " + t);
                    restore(decor);
                }
                return true;
            }
        });
    }

    // ------------------------------------------------------------- fx == 1: hand-over

    /** Keep the real panel invisible while the ellipse morphs, then fade it in under the pill. */
    private static void handover(final View decor, int mdur, long sinceKey) {
        long delay = Math.max(0L, Math.round(0.80 * mdur) - sinceKey);
        long fade = Math.round(0.20 * mdur) + 60;
        decor.setAlpha(0f);
        decor.animate().alpha(1f).setStartDelay(delay).setDuration(fade)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        restore(decor);
                    }
                }).start();
        // Safety net: the panel can never be left invisible.
        decor.postDelayed(new Runnable() {
            @Override
            public void run() {
                restore(decor);
            }
        }, delay + fade + 500);
    }

    @SuppressWarnings("deprecation")
    private static void report(View decor, ConfigClient cc) {
        try {
            Context ctx = decor.getContext();
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            Display display = wm.getDefaultDisplay();
            DisplayMetrics dm = new DisplayMetrics();
            display.getRealMetrics(dm);
            RectF r = findPill(decor, dm.widthPixels, dm.heightPixels);
            if (r == null) r = new RectF();                  // zeros = "open, bounds unknown"
            send(ctx, Signal.panelOpen(Math.round(r.left), Math.round(r.top),
                    Math.round(r.right), Math.round(r.bottom)));
        } catch (Throwable t) {
            XposedBridge.log("EdgeGlow: report failed: " + t);
        }
    }

    // ------------------------------------------------------------- finding the pill

    private static RectF findPill(View decor, int sw, int sh) {
        // 1) well-known SystemUI ids, tightest plausible one wins
        String[] ids = {"volume_dialog_background", "volume_dialog_container", "volume_dialog",
                "volume_dialog_content", "volume_dialog_rows"};
        RectF best = null;
        for (String n : ids) {
            int id = decor.getResources().getIdentifier(n, "id", SYSTEMUI);
            if (id == 0) continue;
            View v = decor.findViewById(id);
            if (v == null || v.getVisibility() != View.VISIBLE || v.getWidth() <= 0) continue;
            RectF r = restRect(v, decor);
            if (plausible(r, sw, sh) && (best == null || r.width() < best.width())) best = r;
        }
        if (best != null) return best;

        // 2) any plausible view with a background; the largest is the panel container
        RectF[] holder = new RectF[1];
        float[] area = new float[1];
        collect(decor, decor, sw, sh, holder, area);
        if (holder[0] != null) return holder[0];

        // 3) the dialog window itself, if it is panel-sized
        RectF d = restRect(decor, decor);
        return plausible(d, sw, sh) ? d : null;
    }

    private static void collect(View v, View root, int sw, int sh, RectF[] best, float[] bestArea) {
        if (v.getVisibility() != View.VISIBLE || v.getWidth() <= 0 || v.getHeight() <= 0) return;
        if (v != root && v.getBackground() != null) {
            RectF r = restRect(v, root);
            float a = r.width() * r.height();
            if (plausible(r, sw, sh) && a > bestArea[0]) {
                bestArea[0] = a;
                best[0] = r;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), root, sw, sh, best, bestArea);
        }
    }

    private static boolean plausible(RectF r, int sw, int sh) {
        return r.width() >= 0.04f * sw && r.width() <= 0.45f * sw
                && r.height() >= 0.20f * sh && r.height() <= 0.97f * sh
                && r.height() > r.width() * 1.5f;
    }

    /** On-screen bounds of v with the translations of v and its ancestors removed (= where it settles). */
    private static RectF restRect(View v, View root) {
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        float tx = 0f, ty = 0f;
        View cur = v;
        while (cur != null) {
            tx += cur.getTranslationX();
            ty += cur.getTranslationY();
            ViewParent p = cur.getParent();
            cur = (cur != root && p instanceof View) ? (View) p : null;
        }
        return new RectF(loc[0] - tx, loc[1] - ty, loc[0] - tx + v.getWidth(), loc[1] - ty + v.getHeight());
    }

    private static boolean hasVolumeView(View decor) {
        String[] names = {"volume_dialog", "volume_dialog_container", "volume_dialog_rows"};
        for (String n : names) {
            int id = decor.getResources().getIdentifier(n, "id", SYSTEMUI);
            if (id != 0 && decor.findViewById(id) != null) return true;
        }
        return false;
    }

    // ------------------------------------------------------------- fx == 0: classic scale

    @SuppressWarnings("deprecation")
    private static void grow(final View decor, Cfg c) {
        Context ctx = decor.getContext();
        WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        Display display = wm.getDefaultDisplay();
        DisplayMetrics dm = new DisplayMetrics();
        display.getRealMetrics(dm);

        // Origin = middle of the volume rocker on the screen edge (same maths as the glow).
        GlowSpec up = GlowSpec.compute(c, Cfg.UP, display.getRotation(), dm.widthPixels, dm.heightPixels, dm.density);
        GlowSpec down = GlowSpec.compute(c, Cfg.DOWN, display.getRotation(), dm.widthPixels, dm.heightPixels, dm.density);
        float cx = (up.x + up.w / 2f + down.x + down.w / 2f) / 2f;
        float cy = (up.y + up.h / 2f + down.y + down.h / 2f) / 2f;
        float ox, oy;
        switch (up.edge) {
            case GlowView.RIGHT: ox = dm.widthPixels; oy = cy; break;
            case GlowView.LEFT:  ox = 0;              oy = cy; break;
            case GlowView.TOP:   ox = cx;             oy = 0;  break;
            default:             ox = cx;             oy = dm.heightPixels; break;
        }

        int[] loc = new int[2];
        decor.getLocationOnScreen(loc);
        decor.setPivotX(ox - loc[0]);
        decor.setPivotY(oy - loc[1]);
        decor.setScaleX(0.15f);
        decor.setScaleY(0.15f);
        decor.setAlpha(0f);

        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(300);
        a.setInterpolator(new DecelerateInterpolator(1.8f));
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float t = (float) animation.getAnimatedValue();
                float s = 0.15f + 0.85f * t;
                decor.setScaleX(s);
                decor.setScaleY(s);
                decor.setAlpha(Math.min(1f, t * 2.5f));
            }
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                restore(decor);
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                restore(decor);
            }
        });
        a.start();
        decor.postDelayed(new Runnable() {
            @Override
            public void run() {
                restore(decor);
            }
        }, 800);
    }

    private static void restore(View v) {
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setAlpha(1f);
    }

    // ------------------------------------------------------------------- logging

    private static void log(String cls, CharSequence title, boolean vol) {
        synchronized (SEEN) {
            if (SEEN.size() >= 25 || !SEEN.add(cls + "|" + title)) return;
        }
        XposedBridge.log("EdgeGlow: dialog " + cls + " title=" + title + (vol ? "  -> volume panel" : ""));
    }

    /** One-time dump of the panel's view tree so its layout can be identified from the log. */
    private static void dumpTree(View decor) {
        synchronized (PanelHook.class) {
            if (dumped) return;
            dumped = true;
        }
        int[] count = {0};
        XposedBridge.log("EdgeGlow: volume panel view tree (screen bounds):");
        dump(decor, 0, count);
    }

    private static void dump(View v, int depth, int[] count) {
        if (count[0]++ >= 70 || depth > 7) return;
        String id = "-";
        try {
            if (v.getId() != View.NO_ID) id = v.getResources().getResourceEntryName(v.getId());
        } catch (Throwable ignored) {
            // no readable id
        }
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        StringBuilder sb = new StringBuilder("EdgeGlow:  ");
        for (int i = 0; i < depth; i++) sb.append("  ");
        sb.append(v.getClass().getSimpleName()).append(" #").append(id)
                .append(" [").append(loc[0]).append(',').append(loc[1]).append(' ')
                .append(v.getWidth()).append('x').append(v.getHeight()).append(']')
                .append(v.getVisibility() == View.VISIBLE ? "" : " (hidden)");
        XposedBridge.log(sb.toString());
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dump(g.getChildAt(i), depth + 1, count);
        }
    }

    private static boolean has(CharSequence s, String needle) {
        return s != null && s.toString().toLowerCase(Locale.ROOT).contains(needle);
    }
}
