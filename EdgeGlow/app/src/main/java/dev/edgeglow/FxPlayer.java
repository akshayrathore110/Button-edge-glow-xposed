package dev.edgeglow;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.animation.LinearInterpolator;

import java.util.Random;

/** Animation drivers for FxView. Each call returns the running animator (cancel it to stop). */
final class FxPlayer {
    /** Supplies the panel pill bounds, in the FxView's own coordinates, every frame. */
    interface Target {
        void get(RectF out);
    }

    private FxPlayer() {}

    /** Ellipse pops in at the anchor, morphs into the pill, then fades out as the real panel appears. */
    static ValueAnimator morph(final FxView v, final float ax, final float ay, final int edge,
                               final Target target, int durationMs, final Runnable done) {
        final RectF pill = new RectF();
        v.setMorphOn(true);
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(durationMs);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float t = animation.getAnimatedFraction();
                float pop = clamp01(t / 0.20f);
                float m = easeInOut(clamp01((t - 0.18f) / 0.70f));
                float fade = clamp01((t - 0.86f) / 0.14f);
                target.get(pill);
                v.setMorph(ax, ay, edge, pill, pop, m, fade);
            }
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled) return;
                v.setMorphOn(false);
                if (done != null) done.run();
            }
        });
        a.start();
        return a;
    }

    /** Lightning from (x0,y0) on the screen edge to (x1,y1) on the panel body, with a rim flash on the panel. */
    static ValueAnimator bolt(final FxView v, float x0, float y0, float x1, float y1,
                              RectF pill, final Runnable done) {
        float dp = v.dp();
        Random rnd = new Random(System.nanoTime());
        build(v.pathA(), x0, y0, x1, y1, rnd, dp);
        build(v.pathB(), x0, y0, x1, y1, rnd, dp);
        v.rimRect().set(pill);
        v.setBoltOn(true);

        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(200);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float f = animation.getAnimatedFraction();
                float alpha;                                   // crackle: bright, dip, bright, fade
                if (f < 0.12f) alpha = f / 0.12f;
                else if (f < 0.28f) alpha = 1f;
                else if (f < 0.36f) alpha = 0.35f;
                else if (f < 0.55f) alpha = 1f;
                else alpha = 1f - (f - 0.55f) / 0.45f;
                float rimA = f < 0.12f ? 0f : 1f - (f - 0.12f) / 0.88f;
                v.setBolt(alpha, f >= 0.30f, rimA);
            }
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled) return;
                v.setBoltOn(false);
                if (done != null) done.run();
            }
        });
        a.start();
        return a;
    }

    /** Jagged bolt (midpoint displacement) with one short fork. */
    private static void build(Path p, float x0, float y0, float x1, float y1, Random r, float dp) {
        p.reset();
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.hypot(dx, dy);
        p.moveTo(x0, y0);
        if (len < 1f) {
            p.lineTo(x1, y1);
            return;
        }
        float nx = -dy / len, ny = dx / len;
        float amp = Math.max(7f * dp, 0.11f * len);
        int n = 8;
        float fx = x0, fy = y0;
        for (int i = 1; i < n; i++) {
            float t = i / (float) n;
            float off = (r.nextFloat() * 2f - 1f) * amp;
            float x = x0 + dx * t + nx * off;
            float y = y0 + dy * t + ny * off;
            p.lineTo(x, y);
            if (i == 3) {
                fx = x;
                fy = y;
            }
        }
        p.lineTo(x1, y1);

        // fork: leaves vertex 3 at about +-35 degrees and dies out after ~35 % of the length
        double ang = Math.atan2(dy, dx) + (r.nextBoolean() ? 0.6 : -0.6);
        float fl = len * 0.35f;
        float mx = fx + (float) Math.cos(ang) * fl * 0.5f + nx * (r.nextFloat() - 0.5f) * amp * 0.6f;
        float my = fy + (float) Math.sin(ang) * fl * 0.5f + ny * (r.nextFloat() - 0.5f) * amp * 0.6f;
        p.moveTo(fx, fy);
        p.lineTo(mx, my);
        p.lineTo(fx + (float) Math.cos(ang) * fl, fy + (float) Math.sin(ang) * fl);
    }

    private static float clamp01(float x) {
        return x < 0f ? 0f : Math.min(x, 1f);
    }

    private static float easeInOut(float x) {
        return x < 0.5f ? 4f * x * x * x : 1f - (float) Math.pow(-2f * x + 2f, 3) / 2f;
    }
}
