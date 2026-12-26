package dev.edgeglow;

import android.graphics.RectF;
import android.os.SystemClock;

/**
 * What system_server knows about the system volume panel. Filled by signals from System UI.
 * If System UI is not hooked, nothing arrives and a sensible default pill is used.
 */
final class PanelState {
    static final PanelState I = new PanelState();
    private static final long OPEN_TTL_MS = 6000;

    private volatile boolean open, known;
    private volatile long at;
    private volatile float l, t, r, b;
    private volatile int ksw, ksh;

    private PanelState() {}

    void setOpen(float l, float t, float r, float b, int sw, int sh) {
        this.l = l; this.t = t; this.r = r; this.b = b;
        ksw = sw; ksh = sh;
        known = true;
        open = true;
        at = SystemClock.uptimeMillis();
    }

    /** Panel is open but its bounds could not be measured: keep the last/default pill. */
    void setOpenDefault() {
        open = true;
        at = SystemClock.uptimeMillis();
    }

    void setClosed() {
        open = false;
    }

    /** A key press keeps the panel on screen for longer, so refresh the timeout. */
    void touch() {
        at = SystemClock.uptimeMillis();
    }

    boolean isOpen() {
        return open && SystemClock.uptimeMillis() - at < OPEN_TTL_MS;
    }

    /** Pill bounds in screen pixels: real ones if known for this screen size, else a default. */
    void get(RectF out, int sw, int sh, int edge) {
        if (known && ksw == sw && ksh == sh) out.set(l, t, r, b);
        else defaultRect(out, sw, sh, edge);
    }

    /** Proportions measured from the Android 16 panel (right edge, ~82 px wide on a 720 px screen). */
    static void defaultRect(RectF out, int sw, int sh, int edge) {
        if (edge == GlowView.LEFT) out.set(sw * 0.028f, sh * 0.247f, sw * 0.142f, sh * 0.759f);
        else out.set(sw * 0.858f, sh * 0.247f, sw * 0.972f, sh * 0.759f);
    }
}
