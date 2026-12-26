package dev.edgeglow;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Draws the two volume-key effects with plain shapes (no bitmaps):
 *  - morph: a very bright vertical ellipse at the button that turns into the volume panel's pill.
 *           Its area is kept constant while it changes shape.
 *  - bolt:  a yellow/blue lightning bolt from the button to the panel body, plus a rim flash on the panel.
 * All drawing state is set by FxPlayer; this view allocates nothing while animating.
 */
public final class FxView extends View {
    private static final float K_ASPECT = 2.4f;                       // ellipse height / width at the start
    private static final float[] HALO_K = {5f, 12f, 22f, 36f};         // dp
    private static final float[] HALO_A = {0.38f, 0.24f, 0.13f, 0.06f};

    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF tmp = new RectF();
    private final RectF target = new RectF();
    private final RectF rim = new RectF();
    private final Path pathA = new Path();
    private final Path pathB = new Path();

    private boolean night = true;
    private int haloRgb = 0x6EA8FF;
    private float intensity = 1f;

    private boolean morphOn;
    private float ax, ay, pop, morph, fade;
    private int edge;

    private boolean boltOn, useB;
    private float boltAlpha, rimAlpha;

    public FxView(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    float dp() {
        return dp;
    }

    Path pathA() {
        return pathA;
    }

    Path pathB() {
        return pathB;
    }

    RectF rimRect() {
        return rim;
    }

    public void setStyle(boolean nightMode, int haloColor, int intensityPct) {
        night = nightMode;
        haloRgb = haloColor & 0xFFFFFF;
        intensity = intensityPct / 100f;
    }

    void setMorphOn(boolean on) {
        morphOn = on;
        invalidate();
    }

    void setMorph(float anchorX, float anchorY, int screenEdge, RectF pill, float popIn, float morphT, float fadeOut) {
        ax = anchorX;
        ay = anchorY;
        edge = screenEdge;
        target.set(pill);
        pop = popIn;
        morph = morphT;
        fade = fadeOut;
        invalidate();
    }

    void setBoltOn(boolean on) {
        boltOn = on;
        invalidate();
    }

    void setBolt(float alpha, boolean second, float rimA) {
        boltAlpha = alpha;
        useB = second;
        rimAlpha = rimA;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (morphOn) drawMorph(c);
        if (boltOn) drawBolt(c);
    }

    private void drawMorph(Canvas c) {
        float alpha = Math.min(1f, pop * 1.4f) * (1f - fade);
        if (alpha <= 0.01f) return;

        float wp = Math.max(target.width(), 8f * dp);
        float hp = Math.max(target.height(), wp * 1.6f);
        double area = wp * (hp - wp) + Math.PI * wp * wp / 4.0;           // stadium (pill) area
        float he = (float) (2.0 * Math.sqrt(K_ASPECT * area / Math.PI));   // start ellipse height
        float a0 = (float) (area / (Math.PI * (he / 2f)));                 // start ellipse half width

        float scx, scy;                                                    // start centre, pushed in from the edge
        switch (edge) {
            case GlowView.RIGHT: scx = ax - a0 * 0.55f; scy = ay; break;
            case GlowView.LEFT:  scx = ax + a0 * 0.55f; scy = ay; break;
            case GlowView.TOP:   scx = ax; scy = ay + he * 0.22f; break;
            default:             scx = ax; scy = ay - he * 0.22f; break;
        }

        float e = morph;
        float h = lerp(he, hp, e);
        float cx = lerp(scx, target.centerX(), e);
        float cy = lerp(scy, target.centerY(), e);
        float ry = Math.min(lerp(h / 2f, wp / 2f, e), h / 2f);
        // width that keeps the area constant for a rounded rect with corner radii (w/2, ry)
        float w = (float) (area / (h - (4.0 - Math.PI) * ry / 2.0));
        float rx = w / 2f;

        float s = 0.55f + 0.45f * Math.min(1f, pop);                       // pop-in
        rx *= s;
        ry *= s;
        float hh = h * s;

        for (int i = 0; i < HALO_K.length; i++) {
            float k = HALO_K[i] * dp;
            tmp.set(cx - rx - k, cy - hh / 2f - k, cx + rx + k, cy + hh / 2f + k);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(argb(HALO_A[i] * alpha * intensity, haloRgb));
            c.drawRoundRect(tmp, rx + k, ry + k, fill);
        }
        rect.set(cx - rx, cy - hh / 2f, cx + rx, cy + hh / 2f);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(argb(alpha, night ? 0xFFFFFF : 0x090D12));           // neon white / deep dark core
        c.drawRoundRect(rect, rx, ry, fill);
        if (!night) {                                                      // light mode: white rim keeps it crisp
            line.setStrokeWidth(2.5f * dp);
            line.setColor(argb(alpha, 0xFFFFFF));
            c.drawRoundRect(rect, rx, ry, line);
        }
    }

    private void drawBolt(Canvas c) {
        float a = boltAlpha;
        int blue = night ? 0x3D7BFF : 0x0A3CCB;
        int yellow = night ? 0xFFE04D : 0xFFB300;
        if (a > 0.01f) {
            Path p = useB ? pathB : pathA;
            line.setStrokeWidth(18f * dp);
            line.setColor(argb(0.20f * a, blue));
            c.drawPath(p, line);
            line.setStrokeWidth(9f * dp);
            line.setColor(argb(0.45f * a, blue));
            c.drawPath(p, line);
            line.setStrokeWidth(4.5f * dp);
            line.setColor(argb(0.95f * a, yellow));
            c.drawPath(p, line);
            line.setStrokeWidth(1.6f * dp);
            line.setColor(argb(0.95f * a, 0xFFFFFF));
            c.drawPath(p, line);
        }
        if (rimAlpha > 0.01f && rim.width() > 0f) {
            float r = rim.width() / 2f;
            line.setStrokeWidth(10f * dp);
            line.setColor(argb(0.25f * rimAlpha, blue));
            c.drawRoundRect(rim, r, r, line);
            line.setStrokeWidth(3f * dp);
            line.setColor(argb(0.9f * rimAlpha, yellow));
            c.drawRoundRect(rim, r, r, line);
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static int argb(float a, int rgb) {
        int ai = Math.round(Math.max(0f, Math.min(1f, a)) * 255f);
        return (ai << 24) | (rgb & 0xFFFFFF);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
