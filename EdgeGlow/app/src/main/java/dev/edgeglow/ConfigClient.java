package dev.edgeglow;

import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;

/**
 * Reads the settings from the module app's ConfigProvider and keeps them cached.
 * The app calls notifyChange() after every edit, which only flips a "dirty" flag here,
 * so there is no polling and no work unless something actually changed.
 * Messages under /signal are handed to the optional listener instead.
 */
final class ConfigClient {
    interface SignalListener {
        void onSignal(Uri uri);
    }

    private static final long RETRY_MS = 30_000L;

    private final Context ctx;
    private final Handler bg;
    private final SignalListener listener;
    private final Uri uri = Uri.parse("content://" + Cfg.AUTHORITY);

    private volatile Cfg cfg = new Cfg();
    private volatile boolean dirty = true;
    private volatile boolean loading;
    private volatile long retryAt;

    private final Runnable loadTask = new Runnable() {
        @Override
        public void run() {
            try {
                load();
            } finally {
                loading = false;
            }
        }
    };

    ConfigClient(Context context, Handler background, SignalListener signals) {
        ctx = context;
        bg = background;
        listener = signals;
        bg.post(new Runnable() {
            @Override
            public void run() {
                try {
                    ctx.getContentResolver().registerContentObserver(uri, true, new ContentObserver(bg) {
                        @Override
                        public void onChange(boolean selfChange, Uri changed) {
                            if (Signal.isSignal(changed)) {
                                if (listener != null) {
                                    try {
                                        listener.onSignal(changed);
                                    } catch (Throwable ignored) {
                                        // a bad message must never break anything
                                    }
                                }
                                return;
                            }
                            dirty = true;
                        }
                    });
                } catch (Throwable ignored) {
                    // no change notifications: we simply keep the last config
                }
            }
        });
    }

    void post(Runnable r) {
        bg.post(r);
    }

    Context context() {
        return ctx;
    }

    /** Never blocks. Returns the cached config and refreshes it in the background if needed. */
    Cfg get() {
        if (dirty && !loading && SystemClock.uptimeMillis() >= retryAt) {
            loading = true;
            bg.post(loadTask);
        }
        return cfg;
    }

    /** Blocks on the provider call. Only for use on the background thread. */
    Cfg getNow() {
        if (dirty && SystemClock.uptimeMillis() >= retryAt) load();
        return cfg;
    }

    private void load() {
        dirty = false;
        try {
            Bundle b = ctx.getContentResolver().call(Cfg.AUTHORITY, "get", null, null);
            if (b != null) {
                cfg = Cfg.fromBundle(b);
                return;
            }
        } catch (Throwable ignored) {
            // module app missing / storage still locked -> keep defaults, retry later
        }
        dirty = true;
        retryAt = SystemClock.uptimeMillis() + RETRY_MS;
    }
}
