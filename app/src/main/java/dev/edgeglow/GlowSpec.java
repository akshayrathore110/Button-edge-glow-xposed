package dev.edgeglow;

/**
 * Pure geometry: where (in screen pixels) the glow window goes for a given key,
 * taking the current display rotation into account so the glow always stays on
 * the physical side of the phone where the button really is.
 */
final class GlowSpec {
    final int x, y, w, h, edge;

    private GlowSpec(int x, int y, int w, int h, int edge) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.edge = edge;
    }

    /**
     * @param rotation Surface.ROTATION_* (0..3, each step = phone turned 90 degrees counter-clockwise)
     */
    static GlowSpec compute(Cfg c, int key, int rotation, int sw, int sh, float density) {
        // Natural edges, counter-clockwise starting at the right: RIGHT(0) TOP(1) LEFT(2) BOTTOM(3).
        int natural = c.side[key] == 1 ? GlowView.LEFT : GlowView.RIGHT;
        int edge = (natural + rotation) & 3;

        float p = c.pos[key] / 100f;          // measured from the natural top of the phone
        if (rotation >= 2) p = 1f - p;        // natural top ends up at the bottom / right

        int thick = Math.round(c.thick * density);
        int len = Math.round(c.len * density);

        int x, y, w, h;
        if (edge == GlowView.RIGHT || edge == GlowView.LEFT) {
            w = Math.min(thick, sw);
            h = Math.min(len, sh);
            y = Cfg.clamp(Math.round(p * sh - h / 2f), 0, sh - h);
            x = edge == GlowView.RIGHT ? sw - w : 0;
        } else {
            w = Math.min(len, sw);
            h = Math.min(thick, sh);
            x = Cfg.clamp(Math.round(p * sw - w / 2f), 0, sw - w);
            y = edge == GlowView.TOP ? 0 : sh - h;
        }
        return new GlowSpec(x, y, w, h, edge);
    }

    /** Screen edge (GlowView.RIGHT/TOP/LEFT/BOTTOM) the key sits on for the current rotation. */
    static int edgeOf(Cfg c, int key, int rotation) {
        int natural = c.side[key] == 1 ? GlowView.LEFT : GlowView.RIGHT;
        return (natural + rotation) & 3;
    }

    /** The exact point on the screen edge next to the physical button. */
    static float[] anchor(Cfg c, int key, int rotation, int sw, int sh) {
        int edge = edgeOf(c, key, rotation);
        float p = c.pos[key] / 100f;
        if (rotation >= 2) p = 1f - p;
        switch (edge) {
            case GlowView.RIGHT: return new float[]{sw, p * sh};
            case GlowView.LEFT:  return new float[]{0f, p * sh};
            case GlowView.TOP:   return new float[]{p * sw, 0f};
            default:             return new float[]{p * sw, sh};
        }
    }

    boolean sameAs(GlowSpec o) {
        return o != null && x == o.x && y == o.y && w == o.w && h == o.h && edge == o.edge;
    }
}
