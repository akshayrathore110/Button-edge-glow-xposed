package dev.edgeglow;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;

import java.util.HashMap;
import java.util.Map;

/**
 * Snapshot of the user's settings. Every value is an int (booleans are 0/1) so the same
 * data travels unchanged through SharedPreferences and the ContentProvider Bundle.
 */
public final class Cfg {
    public static final String AUTHORITY = "dev.edgeglow.config";
    public static final String PREFS = "config";

    public static final int UP = 0, DOWN = 1, POWER = 2;
    private static final String[] NAMES = {"up", "down", "power"};
    private static final int[] DEF_POS = {27, 37, 50};

    // global keys
    public static final String K_THICK = "thick";   // dp the glow reaches into the screen
    public static final String K_LEN = "len";       // dp along the edge
    public static final String K_INTEN = "inten";   // 5..100 %
    public static final String K_DECAY = "decay";   // fade-out ms
    public static final String K_HOT = "hot";       // bright edge line on/off
    public static final String K_GRAD = "grad";     // gradient on/off
    public static final String K_SCOL = "scol";     // start colour source
    public static final String K_SCUST = "scust";   // start custom ARGB
    public static final String K_ECOL = "ecol";     // end colour source
    public static final String K_ECUST = "ecust";   // end custom ARGB
    public static final String K_MSRC = "msrc";     // 0 = live Monet, 1 = Monet saved by the app
    public static final String K_TONE = "tone";     // 0..4 -> 100,200,300,400,500
    public static final String K_PANEL = "panel";   // volume panel grows out of the glow
    public static final String K_RSTART = "rstart"; // Monet start colour saved by the app
    public static final String K_REND = "rend";     // Monet end colour saved by the app
    public static final String K_FX = "fx";         // volume keys: 0 classic glow, 1 ellipse + lightning
    public static final String K_BOLT = "bolt";     // lightning while the panel is open
    public static final String K_MDUR = "mdur";     // ellipse -> panel morph duration, ms

    // colour sources: 0 Monet, 1 Monet alt (tertiary), 2 White, 3 Custom
    public static final int SRC_WHITE = 2, SRC_CUSTOM = 3;

    /** [accent * 5 + tone]; accent 0 = accent1 (primary), 1 = accent3 (tertiary). Compile-time constants. */
    private static final int[] MONET = {
            android.R.color.system_accent1_100, android.R.color.system_accent1_200,
            android.R.color.system_accent1_300, android.R.color.system_accent1_400,
            android.R.color.system_accent1_500,
            android.R.color.system_accent3_100, android.R.color.system_accent3_200,
            android.R.color.system_accent3_300, android.R.color.system_accent3_400,
            android.R.color.system_accent3_500,
    };

    public final int[] enabled = {1, 1, 1};
    public final int[] side = {0, 0, 0};            // 0 = right edge, 1 = left edge (natural orientation)
    public final int[] pos = DEF_POS.clone();       // 0..100 % from the top of the phone
    public int thick = 48, len = 260, inten = 100, decay = 500;
    public int hot = 1, grad = 1;
    public int scol = 0, scust = 0xFFFF3B30, ecol = 1, ecust = 0xFFFFFFFF;
    public int msrc = 0, tone = 2, panel = 1, rstart = 0, rend = 0;
    public int fx = 1, bolt = 1, mdur = 440;

    public static String k(String base, int key) {
        return base + "_" + NAMES[key];
    }

    public static int defaultPos(int key) {
        return DEF_POS[key];
    }

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static Cfg load(SharedPreferences sp) {
        return fromMap(sp.getAll());
    }

    @SuppressWarnings("deprecation")
    public static Cfg fromBundle(Bundle b) {
        Map<String, Object> m = new HashMap<>();
        for (String key : b.keySet()) m.put(key, b.get(key));
        return fromMap(m);
    }

    public static Cfg fromMap(Map<String, ?> m) {
        Cfg c = new Cfg();
        for (int i = 0; i < 3; i++) {
            c.enabled[i] = gi(m, k("en", i), 1) != 0 ? 1 : 0;
            c.side[i] = gi(m, k("side", i), 0) != 0 ? 1 : 0;
            c.pos[i] = clamp(gi(m, k("pos", i), DEF_POS[i]), 0, 100);
        }
        c.thick = clamp(gi(m, K_THICK, c.thick), 12, 200);
        c.len = clamp(gi(m, K_LEN, c.len), 60, 800);
        c.inten = clamp(gi(m, K_INTEN, c.inten), 5, 100);
        c.decay = clamp(gi(m, K_DECAY, c.decay), 100, 3000);
        c.hot = gi(m, K_HOT, 1) != 0 ? 1 : 0;
        c.grad = gi(m, K_GRAD, 1) != 0 ? 1 : 0;
        c.scol = clamp(gi(m, K_SCOL, c.scol), 0, 3);
        c.scust = gi(m, K_SCUST, c.scust);
        c.ecol = clamp(gi(m, K_ECOL, c.ecol), 0, 3);
        c.ecust = gi(m, K_ECUST, c.ecust);
        c.msrc = gi(m, K_MSRC, 0) != 0 ? 1 : 0;
        c.tone = clamp(gi(m, K_TONE, c.tone), 0, 4);
        c.panel = gi(m, K_PANEL, 1) != 0 ? 1 : 0;
        c.rstart = gi(m, K_RSTART, 0);
        c.rend = gi(m, K_REND, 0);
        c.fx = gi(m, K_FX, 1) != 0 ? 1 : 0;
        c.bolt = gi(m, K_BOLT, 1) != 0 ? 1 : 0;
        c.mdur = clamp(gi(m, K_MDUR, c.mdur), 250, 900);
        return c;
    }

    /** Colour at the edge (opaque RGB). Called from a background thread, never the input thread. */
    public int startColor(Context ctx) {
        return resolve(ctx, scol, scust, rstart);
    }

    /** Colour at the outer fringe. Same as the start colour when the gradient is off. */
    public int endColor(Context ctx) {
        return grad == 0 ? startColor(ctx) : resolve(ctx, ecol, ecust, rend);
    }

    private int resolve(Context ctx, int src, int custom, int saved) {
        if (src == SRC_WHITE) return 0xFFFFFFFF;
        if (src == SRC_CUSTOM) return 0xFF000000 | custom;
        if (msrc == 0 && Build.VERSION.SDK_INT >= 31) {
            try {
                return live(ctx, src, tone);
            } catch (Throwable ignored) {
                // fall through to the colour saved by the app
            }
        }
        if (saved != 0) return 0xFF000000 | saved;
        return 0xFF000000 | custom;
    }

    public static int live(Context ctx, int accent, int tone) {
        return 0xFF000000 | ctx.getColor(MONET[clamp(accent, 0, 1) * 5 + clamp(tone, 0, 4)]);
    }

    private static int gi(Map<String, ?> m, String key, int def) {
        Object o = m.get(key);
        if (o instanceof Integer) return (Integer) o;
        if (o instanceof Boolean) return ((Boolean) o) ? 1 : 0;
        return def;
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
