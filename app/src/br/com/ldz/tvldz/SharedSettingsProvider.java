package br.com.ldz.tvldz;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/** Internal settings bridge for the app's secondary processes. */
public final class SharedSettingsProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://br.com.ldz.tvldz.settings");

    @Override public boolean onCreate() { return true; }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        switch (method) {
            case "snapshot": return Prefs.sharedSnapshot();
            case "photos": Prefs.setPhotos(Boolean.parseBoolean(arg)); return Prefs.sharedSnapshot();
            case "selectedPhoto": Prefs.setSelectedPhoto(arg); return Prefs.sharedSnapshot();
            default: throw new IllegalArgumentException("Unknown settings operation");
        }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
