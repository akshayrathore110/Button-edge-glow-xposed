package dev.edgeglow;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.animation.LinearInterpolator;

/** Quick swell-in, then a soft fade-out. One animator, runs only while the glow is visible. */
final class GlowAnim {
    private static final int ATTACK_MS = 80;

    private GlowAnim() {}

    static ValueAnimator start(final GlowView view, int decayMs, final Runnable onFinished) {
        final float total = ATTACK_MS + decayMs;
        final float split = ATTACK_MS / total;

        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration((long) total);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float t = animation.getAnimatedFraction();
                if (t < split) {
                    float p = t / split;
                    float e = 1f - (1f - p) * (1f - p);      // decelerate
                    view.setGlow(e, 0.6f + 0.4f * e);
                } else {
                    float q = (t - split) / (1f - split);
                    float r = 1f - q;
                    view.setGlow(r * r, 1f);                  // quick drop, soft tail
                }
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
                if (!cancelled && onFinished != null) onFinished.run();
            }
        });
        a.start();
        return a;
    }
}
