package io.freemytv;

import android.app.Activity;
import android.app.AlertDialog;
import android.Manifest;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Explicit, user-controlled migration of preferences and personal photos between package IDs. */
public final class MigrationActivity extends Activity {
    private static final int OPEN_ARCHIVE = 7302, STORAGE_PERMISSION = 7303;
    private static final long MAX_ARCHIVE_BYTES = 120L * 1024L * 1024L;
    private final Map<String, File> stagedPhotos = new HashMap<>();
    private final Map<String, File> stagedFiles = new HashMap<>();
    private JSONObject stagedPreferences;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.init(this);
        String title = Ui.tr("Transfer settings and photos");
        String action = Config.MIGRATION_EXPORT ? Ui.tr("Export settings and photos") : Ui.tr("Import settings and photos");
        String message = Config.MIGRATION_EXPORT
                ? Ui.tr("The archive will be saved in Downloads. It contains your settings, photos and Control LDZ pairing identity. Keep it private.")
                : Ui.tr("Choose the archive exported by the previous TV LDZ app. Its settings and personal photos will be copied here.");
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setPositiveButton(action, (d, w) -> chooseArchive())
                .setNegativeButton(Ui.tr("Back"), (d, w) -> finish())
                .setOnCancelListener(d -> finish()).show();
    }

    private void chooseArchive() {
        if (Config.MIGRATION_EXPORT) {
            if (Build.VERSION.SDK_INT <= 28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, STORAGE_PERMISSION);
                return;
            }
            try { exportToDownloads(); }
            catch (Exception e) { toast(Ui.trf("Migration failed: {error}", "error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())); finish(); }
            return;
        }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(i, OPEN_ARCHIVE); }
        catch (Exception e) { toast(Ui.tr("The Android file picker is unavailable.")); finish(); }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != STORAGE_PERMISSION) return;
        if (results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            try { exportToDownloads(); }
            catch (Exception e) { toast(Ui.trf("Migration failed: {error}", "error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())); }
        } else toast(Ui.tr("Storage permission is needed to save the migration archive."));
        finish();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) { finish(); return; }
        try {
            if (request == OPEN_ARCHIVE && !Config.MIGRATION_EXPORT) {
                importFrom(data.getData());
                toast(Ui.tr("Settings and photos imported. Restart TV LDZ to refresh the home screen."));
            }
        } catch (Exception e) {
            toast(Ui.trf("Migration failed: {error}", "error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
        finish();
    }

    private void exportToDownloads() throws Exception {
        String name = "TV-LDZ-migration-" + System.currentTimeMillis() + ".zip";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri destination = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (destination == null) throw new java.io.IOException("Cannot create archive in Downloads");
            try (OutputStream out = getContentResolver().openOutputStream(destination, "w")) {
                if (out == null) throw new java.io.IOException("Cannot open archive in Downloads");
                exportTo(out);
            }
        } else {
            File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (!downloads.isDirectory() && !downloads.mkdirs()) throw new java.io.IOException("Cannot access Downloads");
            try (OutputStream out = new FileOutputStream(new File(downloads, name))) { exportTo(out); }
        }
        toast(Ui.trf("Settings and photos exported to Downloads: {name}", "name", name));
    }

    private void exportTo(OutputStream raw) throws Exception {
        JSONObject prefs = new JSONObject();
        Map<String, ?> all = getSharedPreferences("settings", MODE_PRIVATE).getAll();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            Object v = e.getValue();
            JSONObject item = new JSONObject();
            if (v instanceof String) item.put("type", "string").put("value", v);
            else if (v instanceof Boolean) item.put("type", "boolean").put("value", v);
            else if (v instanceof Integer) item.put("type", "int").put("value", v);
            else if (v instanceof Long) item.put("type", "long").put("value", v);
            else if (v instanceof Float) item.put("type", "float").put("value", v);
            else if (v instanceof Set) {
                JSONArray values = new JSONArray();
                for (Object s : (Set<?>) v) if (s instanceof String) values.put(s);
                item.put("type", "set").put("value", values);
            } else continue;
            prefs.put(e.getKey(), item);
        }
        File photos = new File(getFilesDir(), "photos");
        File[] images = photos.listFiles();
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(raw))) {
            if (raw == null) throw new java.io.IOException("Cannot open destination");
            put(zip, "manifest.json", new JSONObject().put("format", "TV-LDZ-migration")
                    .put("schema", 1).put("sourcePackage", "io.freemytv").toString().getBytes(StandardCharsets.UTF_8));
            put(zip, "settings.json", prefs.toString().getBytes(StandardCharsets.UTF_8));
            // These files hold the active launcher state and the paired Control LDZ ADB identity.
            for (String name : new String[] {"home-state.json", "adbkey", "adbkey.pub", "remote-keys.txt"}) {
                File file = new File(getFilesDir(), name);
                if (!file.isFile() || file.length() > MAX_ARCHIVE_BYTES) continue;
                zip.putNextEntry(new ZipEntry("files/" + name));
                try (InputStream in = new BufferedInputStream(new FileInputStream(file))) { copy(in, zip, MAX_ARCHIVE_BYTES); }
                zip.closeEntry();
            }
            if (images != null) for (File photo : images) {
                if (!photo.isFile() || !photo.getName().matches("[0-9]{13}-[0-9]+\\.jpg")) continue;
                if (photo.length() > MAX_ARCHIVE_BYTES) throw new java.io.IOException("A photo is too large");
                zip.putNextEntry(new ZipEntry("photos/" + photo.getName()));
                try (InputStream in = new BufferedInputStream(new FileInputStream(photo))) { copy(in, zip, MAX_ARCHIVE_BYTES); }
                zip.closeEntry();
            }
        }
    }

    private void importFrom(Uri source) throws Exception {
        stagedPhotos.clear(); stagedFiles.clear(); stagedPreferences = null;
        File stage = new File(getCacheDir(), "ldz-migration-stage");
        deleteTree(stage); stage.mkdirs();
        long total = 0;
        JSONObject manifest = null;
        try (InputStream raw = getContentResolver().openInputStream(source);
             ZipInputStream zip = new ZipInputStream(new BufferedInputStream(raw))) {
            if (raw == null) throw new java.io.IOException("Cannot open archive");
            byte[] buffer = new byte[16 * 1024];
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                String name = entry.getName();
                if (entry.isDirectory()) continue;
                if (name.equals("manifest.json") || name.equals("settings.json")) {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    int n; while ((n = zip.read(buffer)) != -1) { total += n; if (total > MAX_ARCHIVE_BYTES) throw new java.io.IOException("Archive is too large"); bytes.write(buffer, 0, n); }
                    JSONObject json = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                    if (name.equals("manifest.json")) manifest = json; else stagedPreferences = json;
                } else if (name.matches("photos/[0-9]{13}-[0-9]+\\.jpg")) {
                    File target = new File(stage, name.substring("photos/".length()));
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                        int n; while ((n = zip.read(buffer)) != -1) { total += n; if (total > MAX_ARCHIVE_BYTES) throw new java.io.IOException("Archive is too large"); out.write(buffer, 0, n); }
                    }
                    stagedPhotos.put(target.getName(), target);
                } else if (name.matches("files/(home-state\\.json|adbkey|adbkey\\.pub|remote-keys\\.txt)")) {
                    File target = new File(stage, "file-" + name.substring("files/".length()));
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                        int n; while ((n = zip.read(buffer)) != -1) { total += n; if (total > MAX_ARCHIVE_BYTES) throw new java.io.IOException("Archive is too large"); out.write(buffer, 0, n); }
                    }
                    stagedFiles.put(name.substring("files/".length()), target);
                } else {
                    int n; while ((n = zip.read(buffer)) != -1) { total += n; if (total > MAX_ARCHIVE_BYTES) throw new java.io.IOException("Archive is too large"); }
                }
                zip.closeEntry();
            }
        }
        if (manifest == null || !"TV-LDZ-migration".equals(manifest.optString("format")) || manifest.optInt("schema") != 1 || stagedPreferences == null)
            throw new java.io.IOException("This is not a supported TV LDZ migration archive");

        boolean reactivateHome = false;
        File previousState = stagedFiles.get("home-state.json");
        if (previousState != null) {
            try (InputStream in = new FileInputStream(previousState)) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream(); copy(in, bytes, MAX_ARCHIVE_BYTES);
                JSONObject oldState = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                reactivateHome = HomeMode.FREE.equals(oldState.optString("mode")) && !oldState.optBoolean("homeReverted");
            } catch (Exception ignored) { /* invalid optional state: import preferences/photos without it */ }
        }

        // Commit only after the complete archive has been validated and staged.
        SharedPreferences.Editor editor = getSharedPreferences("settings", MODE_PRIVATE).edit().clear();
        java.util.Iterator<String> keys = stagedPreferences.keys();
        while (keys.hasNext()) {
            String key = keys.next(); JSONObject item = stagedPreferences.getJSONObject(key);
            switch (item.optString("type")) {
                case "string": editor.putString(key, item.getString("value")); break;
                case "boolean": editor.putBoolean(key, item.getBoolean("value")); break;
                case "int": editor.putInt(key, item.getInt("value")); break;
                case "long": editor.putLong(key, item.getLong("value")); break;
                case "float": editor.putFloat(key, (float) item.getDouble("value")); break;
                case "set":
                    java.util.HashSet<String> values = new java.util.HashSet<>();
                    JSONArray array = item.getJSONArray("value"); for (int i = 0; i < array.length(); i++) values.add(array.getString(i));
                    editor.putStringSet(key, values); break;
            }
        }
        if (!editor.commit()) throw new java.io.IOException("Could not save settings");
        Photos.clear(this);
        File targetDir = new File(getFilesDir(), "photos"); targetDir.mkdirs();
        for (File photo : stagedPhotos.values()) {
            File target = new File(targetDir, photo.getName());
            try (InputStream in = new FileInputStream(photo); OutputStream out = new FileOutputStream(target)) { copy(in, out, MAX_ARCHIVE_BYTES); }
        }
        for (Map.Entry<String, File> entry : stagedFiles.entrySet()) {
            File target = new File(getFilesDir(), entry.getKey());
            try (InputStream in = new FileInputStream(entry.getValue()); OutputStream out = new FileOutputStream(target)) { copy(in, out, MAX_ARCHIVE_BYTES); }
        }
        Prefs.reload(); deleteTree(stage);
        // The former package ID was the selected home app. Reapply TV LDZ under its new ID after importing its state.
        if (reactivateHome) {
            HomeMode.request(this, HomeMode.FREE);
            ModeJob.schedule(this, ModeJob.MEMORY, Prefs.fastMode() ? "fast" : HomeMode.FREE, 120_000);
        }
    }

    private static void put(ZipOutputStream zip, String name, byte[] bytes) throws Exception {
        zip.putNextEntry(new ZipEntry(name)); zip.write(bytes); zip.closeEntry();
    }
    private static long copy(InputStream in, OutputStream out, long maximum) throws Exception {
        byte[] buffer = new byte[16 * 1024]; long total = 0; int n;
        while ((n = in.read(buffer)) != -1) { total += n; if (total > maximum) throw new java.io.IOException("Data exceeds limit"); out.write(buffer, 0, n); }
        return total;
    }
    private static void deleteTree(File file) {
        File[] children = file.listFiles(); if (children != null) for (File child : children) deleteTree(child); file.delete();
    }
    private void toast(String value) { Toast.makeText(this, value, Toast.LENGTH_LONG).show(); }
}
