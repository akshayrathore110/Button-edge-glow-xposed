package dev.edgeglow;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;

import java.util.HashMap;
import java.util.Map;

/**
 * Immutable-ish snapshot of the user's settings. Every value is stored as an int
 * (booleans as 0/1) so the same data can travel through SharedPreferences and
 * through the ContentProvider Bundle without any conversion tricks.
 */
public final class Cfg {
    public static final String AUTHORITY = "dev.edgeglow.config";
    public static final String PREFS = "config";

    public static final int UP = 0, DOWN = 1, POWER = 2;
    private static final String[] NAMES = {"up", "down", "power"};
    private static final int[] DEF_POS = {27, 37, 50};

    public static final String K_THICK = "thick";   // dp the glow reaches into the screen
    public static final String K_LEN = "len";       // dp along the edge
    public static final String K_INTEN = "inten";   // 0..100 %
    public static final String K_DECAY = "decay";   // fade-out ms
    public static final String K_CMODE = "cmode";   // 0 Monet live, 1 Monet cached, 2 custom
    public static final String K_SHADE = "shade";   // index into MONET
    public static final String K_CCOLOR = "ccolor"; // custom ARGB
    public static final String K_MCACHE = "mcache"; // Monet colour cached by the app

    /** system_accent* resources are compile-time constants, so this is safe on API < 31. */
    public static final int[] MONET = {
            android.R.color.system_accent1_200,
            android.R.color.system_accent1_300,
            android.R.color.system_accent1_400,
            android.R.color.system_accent1_500,
            android.R.color.system_accent2_200,
            android.R.color.system_accent3_200,
    };

    public final int[] enabled = {1, 1, 1};
    public final int[] side = {0, 0, 0};            // 0 = right edge, 1 = left edge (natural orientation)
    public final int[] pos = DEF_POS.clone();       // 0..100 % from the top of the phone
    public int thick = 36, len = 220, inten = 90, decay = 450;
    public int cmode = 0, shade = 1, ccolor = 0xFF6EA8FF, mcache = 0;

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
        c.thick = clamp(gi(m, K_THICK, c.thick), 8, 200);
        c.len = clamp(gi(m, K_LEN, c.len), 40, 800);
        c.inten = clamp(gi(m, K_INTEN, c.inten), 5, 100);
        c.decay = clamp(gi(m, K_DECAY, c.decay), 100, 3000);
        c.cmode = clamp(gi(m, K_CMODE, c.cmode), 0, 2);
        c.shade = clamp(gi(m, K_SHADE, c.shade), 0, MONET.length - 1);
        c.ccolor = gi(m, K_CCOLOR, c.ccolor);
        c.mcache = gi(m, K_MCACHE, c.mcache);
        return c;
    }

    /** Opaque RGB used for the glow. Called from the key handler thread, never from the input thread. */
    public int color(Context ctx) {
        if (cmode == 0 && Build.VERSION.SDK_INT >= 31) {
            try {
                return monetLive(ctx, shade);
            } catch (Throwable ignored) {
                // fall through to cached / custom
            }
        }
        if (cmode <= 1 && mcache != 0) return 0xFF000000 | mcache;
        return 0xFF000000 | ccolor;
    }

    public static int monetLive(Context ctx, int shade) {
        return 0xFF000000 | ctx.getColor(MONET[clamp(shade, 0, MONET.length - 1)]);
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
