package dev.edgeglow;

import android.net.Uri;

/**
 * Tiny cross-process messages sent with ContentResolver.notifyChange().
 * They MUST live under the ConfigProvider's authority: Android refuses change
 * notifications for authorities that have no provider.
 * Paths under /signal are ignored by the config reloader.
 */
final class Signal {
    static final String PATH = "signal";
    private static final String BASE = "content://" + Cfg.AUTHORITY + "/" + PATH;

    private Signal() {}

    /** system_server -> System UI: a volume key (Cfg.UP / Cfg.DOWN) was pressed. */
    static Uri key(int k) {
        return Uri.parse(BASE + "/key/" + k);
    }

    /** System UI -> system_server: the volume panel is now on screen with these screen bounds. */
    static Uri panelOpen(int l, int t, int r, int b) {
        return Uri.parse(BASE + "/panel/open?l=" + l + "&t=" + t + "&r=" + r + "&b=" + b);
    }

    /** System UI -> system_server: the volume panel was dismissed. */
    static Uri panelClosed() {
        return Uri.parse(BASE + "/panel/closed");
    }

    static boolean isSignal(Uri u) {
        return u != null && u.getPathSegments().size() >= 1 && PATH.equals(u.getPathSegments().get(0));
    }
}
