package dev.edgeglow;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import java.util.Map;

/**
 * Tiny read-only config endpoint. The hook (running in system_server) calls
 * call("get") once and again only after the settings app has called notifyChange().
 * This avoids XSharedPreferences / world-readable files, which are fragile on modern Android.
 */
public final class ConfigProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!"get".equals(method)) return null;
        Context c = getContext();
        if (c == null) return null;
        Bundle out = new Bundle();
        for (Map.Entry<String, ?> e : Cfg.prefs(c).getAll().entrySet()) {
            Object v = e.getValue();
            if (v instanceof Integer) out.putInt(e.getKey(), (Integer) v);
        }
        return out;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
