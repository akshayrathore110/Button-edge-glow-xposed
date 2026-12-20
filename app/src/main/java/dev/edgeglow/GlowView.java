package dev.edgeglow;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * One cached radial gradient, stretched into a half-ellipse that is centred on the
 * screen edge. No bitmaps, no allocations while animating.
 */
public final class GlowView extends View {
    public static final int RIGHT = 0, TOP = 1, LEFT = 2, BOTTOM = 3;

    private static final float[] STOPS = {0f, 0.25f, 0.5f, 0.75f, 1f};
    private static final float[] ALPHAS = {1f, 0.72f, 0.36f, 0.10f, 0f};

    private final Paint paint = new Paint();
    private int edge = RIGHT;
    private int color;
    private boolean hasShader;
    private float intensity = 1f;
    private float glowAlpha = 0f;
    private float glowScale = 1f;

    public GlowView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
    }

    public void configure(int edge, int rgb, int intensityPct) {
        this.edge = edge;
        this.intensity = intensityPct / 100f;
        rgb &= 0x00FFFFFF;
        if (!hasShader || rgb != color) {
            color = rgb;
            int[] cols = new int[ALPHAS.length];
            for (int i = 0; i < cols.length; i++) {
                cols[i] = (Math.round(ALPHAS[i] * 255f) << 24) | rgb;
            }
            paint.setShader(new RadialGradient(0f, 0f, 1f, cols, STOPS, Shader.TileMode.CLAMP));
            hasShader = true;
        }
    }

    public void setGlow(float alpha, float scale) {
        glowAlpha = alpha;
        glowScale = scale;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!hasShader || glowAlpha <= 0f) return;
        int w = getWidth();
        int h = getHeight();
        float cx, cy, rx, ry;
        switch (edge) {
            case RIGHT:
                cx = w; cy = h / 2f; rx = w; ry = h / 2f;
                break;
            case LEFT:
                cx = 0; cy = h / 2f; rx = w; ry = h / 2f;
                break;
            case TOP:
                cx = w / 2f; cy = 0; rx = w / 2f; ry = h;
                break;
            default:
                cx = w / 2f; cy = h; rx = w / 2f; ry = h;
                break;
        }
        paint.setAlpha(Math.round(255f * Math.min(1f, glowAlpha * intensity)));
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(rx * glowScale, ry * glowScale);
        // Unit square in scaled space: the gradient is fully transparent outside the unit circle.
        canvas.drawRect(-1f, -1f, 1f, 1f, paint);
        canvas.restore();
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
