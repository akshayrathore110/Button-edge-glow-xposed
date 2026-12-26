package dev.edgeglow;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * Two cached radial gradients stretched into half-ellipses centred on the screen edge:
 *  - bloom: wide, strong, start colour (at the edge) blending into end colour (outer fringe)
 *  - core:  thin white-hot rim light hugging the edge
 * No bitmaps and no allocations while animating.
 */
public final class GlowView extends View {
    public static final int RIGHT = 0, TOP = 1, LEFT = 2, BOTTOM = 3;

    private static final float[] B_STOPS = {0f, 0.12f, 0.30f, 0.55f, 0.80f, 1f};
    private static final float[] B_ALPHA = {1f, 0.95f, 0.70f, 0.38f, 0.12f, 0f};
    private static final float[] C_STOPS = {0f, 0.35f, 1f};
    private static final float[] C_ALPHA = {1f, 0.55f, 0f};

    private final Paint bloom = new Paint();
    private final Paint core = new Paint();
    private final float density;
    private int edge = RIGHT;
    private int start, end;
    private boolean hot, built;
    private float intensity = 1f;
    private float glowAlpha = 0f;
    private float glowScale = 1f;

    public GlowView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
    }

    public void configure(int edge, int startRgb, int endRgb, int intensityPct, boolean hotCore) {
        this.edge = edge;
        this.intensity = intensityPct / 100f;
        this.hot = hotCore;
        startRgb &= 0x00FFFFFF;
        endRgb &= 0x00FFFFFF;
        if (!built || startRgb != start || endRgb != end) {
            start = startRgb;
            end = endRgb;
            built = true;

            int[] bc = new int[B_STOPS.length];
            for (int i = 0; i < bc.length; i++) {
                bc[i] = argb(B_ALPHA[i], lerp(start, end, B_STOPS[i]));
            }
            bloom.setShader(new RadialGradient(0f, 0f, 1f, bc, B_STOPS, Shader.TileMode.CLAMP));

            int hotRgb = lerp(start, 0xFFFFFF, 0.6f);
            int[] cc = new int[C_STOPS.length];
            for (int i = 0; i < cc.length; i++) cc[i] = argb(C_ALPHA[i], hotRgb);
            core.setShader(new RadialGradient(0f, 0f, 1f, cc, C_STOPS, Shader.TileMode.CLAMP));
        }
    }

    public void setGlow(float alpha, float scale) {
        glowAlpha = alpha;
        glowScale = scale;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!built || glowAlpha <= 0f) return;
        int w = getWidth();
        int h = getHeight();
        float ct = 7f * density;            // thickness of the hot rim
        float s = glowScale;
        float cx, cy, bx, by, kx, ky;       // centre, bloom radii, core radii
        switch (edge) {
            case RIGHT:
                cx = w; cy = h / 2f; bx = w; by = h / 2f;
                kx = Math.min(ct, w); ky = by * 0.75f;
                break;
            case LEFT:
                cx = 0; cy = h / 2f; bx = w; by = h / 2f;
                kx = Math.min(ct, w); ky = by * 0.75f;
                break;
            case TOP:
                cx = w / 2f; cy = 0; bx = w / 2f; by = h;
                kx = bx * 0.75f; ky = Math.min(ct, h);
                break;
            default:
                cx = w / 2f; cy = h; bx = w / 2f; by = h;
                kx = bx * 0.75f; ky = Math.min(ct, h);
                break;
        }
        bloom.setAlpha(Math.round(255f * Math.min(1f, glowAlpha * intensity)));
        draw(canvas, bloom, cx, cy, bx * s, by * s);
        if (hot) {
            core.setAlpha(Math.round(255f * Math.min(1f, glowAlpha * intensity * 1.1f)));
            draw(canvas, core, cx, cy, kx * (edge == RIGHT || edge == LEFT ? 1f : s),
                    ky * (edge == RIGHT || edge == LEFT ? s : 1f));
        }
    }

    private static void draw(Canvas c, Paint p, float cx, float cy, float rx, float ry) {
        c.save();
        c.translate(cx, cy);
        c.scale(rx, ry);
        // Unit square in scaled space: the gradient is fully transparent outside the unit circle.
        c.drawRect(-1f, -1f, 1f, 1f, p);
        c.restore();
    }

    private static int argb(float a, int rgb) {
        return (Math.round(a * 255f) << 24) | (rgb & 0xFFFFFF);
    }

    private static int lerp(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1f - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1f - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1f - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
