package com.tvhome.modern;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * Read-only view of {@link Prefs} for the screensaver in com.local.tvsources:
 * {@code content://com.tvhome.modern.settings/all} returns one row per key (key, value).
 * Nothing here is private: the values are display options, so no permission is required.
 */
public class SettingsProvider extends ContentProvider {

    public static final String AUTHORITY = "com.tvhome.modern.settings";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY + "/all");

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        MatrixCursor c = new MatrixCursor(new String[]{"key", "value"});
        for (String k : Prefs.KEYS) {
            c.addRow(new Object[]{k, Prefs.get(getContext(), k)});
        }
        return c;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.dir/vnd.tvhome.setting";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException("read-only");
    }
}
