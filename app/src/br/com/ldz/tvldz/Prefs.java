package br.com.ldz.tvldz;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Settings changed on the TV itself (TV LDZ > Settings). config.properties only gives the first
 * values; anything the user changes here wins. Read from the :home process (home screen, screensaver, settings).
 */
final class Prefs {
    private Prefs() {}

    /** Remote keys we handle, with the app each opens until the user picks another. Codes read from the TCL's log. */
    static final int KEY_NETFLIX = 4062, KEY_YOUTUBE = 190, KEY_PRIME = 4099, KEY_TCL_CHANNEL = 4020;
    /** The Netflix button on Vestel TVs and Formovie projectors: STEM_1, which the TV hands to its Netflix key receiver (dumpsys window policy). */
    static final int KEY_STEM_NETFLIX = KeyEvent.KEYCODE_STEM_1;
    /** KTC's (NextStar) Tabii button: BUTTON_8, which the TV hands to its hot-key receiver (its log: "keycode = 195"). */
    static final int KEY_KTC_TABII = KeyEvent.KEYCODE_BUTTON_8;
    /** Xiaomi's Mi button: BUTTON_4, which the TV hands to its GlobalKeyReceiver for PatchWall (its log: "keyCode = 191"). */
    static final int KEY_MI = KeyEvent.KEYCODE_BUTTON_4;
    /** Xiaomi's PatchWall button: BUTTON_5, which the TV hands to the same receiver to open PatchWall (its log: "192"). */
    static final int KEY_XIAOMI_PATCHWALL = KeyEvent.KEYCODE_BUTTON_5;
    /** Sony's app buttons, as SONY_KEY + scan code (read from a BRAVIA's log; the key codes are shared). */
    static final int SONY_KEY = 100_000;
    static final int KEY_SONY_CORE = SONY_KEY + 496, KEY_SONY_NETFLIX = SONY_KEY + 583, KEY_SONY_DISNEY = SONY_KEY + 491,
            KEY_SONY_PRIME = SONY_KEY + 490, KEY_SONY_YOUTUBE = SONY_KEY + 485, KEY_SONY_CRUNCHYROLL = SONY_KEY + 507,
            KEY_SONY_PLAY = SONY_KEY + 587;   // the Google Play button of older remotes: BUTTON_8 (BRAVIA 4K UR3, Android 10)
    /**
     * Xiaomi's app buttons (remotes sold in Russia), handed to its hot-key receiver (its log: "dealWithHotkey
     * keycode:199"). None has a default here: "Xiaomi default" (empty) leaves the key to the TV.
     */
    static final int KEY_XIAOMI_OKKO = KeyEvent.KEYCODE_BUTTON_13, KEY_XIAOMI_VK = KeyEvent.KEYCODE_BUTTON_1,
            KEY_XIAOMI_RUTUBE = KeyEvent.KEYCODE_BUTTON_16, KEY_XIAOMI_KION = KeyEvent.KEYCODE_BUTTON_11,
            KEY_XIAOMI_WINK = KeyEvent.KEYCODE_BUTTON_10, KEY_XIAOMI_IVI = KeyEvent.KEYCODE_BUTTON_12;
    /**
     * Hisense's buttons (Q6N, MediaTek, Android TV 12 tested; read from the key filter): global keys for Google TV's
     * home app (launcherx), or Hisense's 607 for Disney+. The gear sends NOTIFICATION; ALL_APPS (284) and PROFILE_SWITCH
     * (288) are API 28/29 names, so numbers here.
     */
    static final int KEY_HISENSE_PRIME = 295, KEY_HISENSE_YOUTUBE = KeyEvent.KEYCODE_BUTTON_3, KEY_HISENSE_DISNEY = 607,
            KEY_HISENSE_APPS = 284, KEY_HISENSE_SETTINGS = KeyEvent.KEYCODE_NOTIFICATION, KEY_HISENSE_PROFILE = 288;
    /** A button's value that opens this home screen's All Apps. */
    static final String ALL_APPS = HomeMode.PKG + "#all";
    static final int[] KEYS = RemoteKeys.HISENSE ? new int[] {KEY_HISENSE_PRIME, KEY_HISENSE_YOUTUBE, KEY_HISENSE_DISNEY,
                    KEY_HISENSE_APPS, KEY_HISENSE_SETTINGS, KEY_HISENSE_PROFILE}
            : RemoteKeys.SONY
            ? new int[] {KEY_SONY_CORE, KEY_SONY_NETFLIX, KEY_SONY_DISNEY, KEY_SONY_PRIME, KEY_SONY_YOUTUBE, KEY_SONY_CRUNCHYROLL,
                    KEY_SONY_PLAY}
            : RemoteKeys.STEM_NETFLIX ? new int[] {KEY_STEM_NETFLIX}
            : RemoteKeys.KTC ? new int[] {KEY_KTC_TABII}
            : RemoteKeys.XIAOMI_PATCHWALL_ONLY ? new int[] {KEY_XIAOMI_PATCHWALL}
            : RemoteKeys.XIAOMI ? new int[] {KEY_MI, KEY_YOUTUBE, KEY_XIAOMI_PATCHWALL, KEY_XIAOMI_OKKO, KEY_XIAOMI_VK,
                    KEY_XIAOMI_RUTUBE, KEY_XIAOMI_KION, KEY_XIAOMI_WINK, KEY_XIAOMI_IVI}
            : new int[] {KEY_NETFLIX, KEY_YOUTUBE, KEY_PRIME, KEY_TCL_CHANNEL};

    /** Bumped by every change: screens compare it to know when to redraw. */
    static volatile int version;

    private static Context app;
    private static boolean owner;
    private static volatile Map<String, ?> shared;

    static void init(Context c) {
        app = c.getApplicationContext();
        String process = processName();
        owner = (app.getPackageName() + ":home").equals(process);
        if (!owner) {
            shared = sp().getAll();
            if (app.getPackageName().equals(process)) {
                app.getContentResolver().registerContentObserver(SharedSettingsProvider.URI, false,
                        new ContentObserver(new Handler(Looper.getMainLooper())) {
                            @Override public void onChange(boolean selfChange) { reload(); }
                        });
            }
            Ui.applyLanguage();
            return;
        }
        // Remove retired recommendation data from versions that stored it locally.
        if (sp().contains("tmdbKey")) sp().edit().remove("tmdbKey").apply();
        SharedPreferences oldPicks = app.getSharedPreferences("recs", Context.MODE_PRIVATE);
        if (!oldPicks.getAll().isEmpty()) oldPicks.edit().clear().apply();
        new File(app.getFilesDir(), "recs-status.json").delete();
        migrateKeys();   // before anything reads the button choices
        Ui.applyLanguage();   // the language picked on the TV, now that it can be read
    }

    /** The TV's own 12/24-hour setting (Settings → System → Date & time). */
    static boolean clock24() {
        return app != null && android.text.format.DateFormat.is24HourFormat(app);
    }

    /** The app's context in this process (null before App.onCreate). */
    static Context context() {
        return app;
    }

    private static SharedPreferences sp() {
        return app.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    private static String processName() {
        if (android.os.Build.VERSION.SDK_INT >= 28) return android.app.Application.getProcessName();
        try (java.io.FileInputStream in = new java.io.FileInputStream("/proc/self/cmdline")) {
            byte[] buffer = new byte[256];
            int size = in.read(buffer), prefix = 0;
            while (prefix < size && buffer[prefix] != 0) prefix++;
            return new String(buffer, 0, prefix, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Could not determine Android process name", e);
        }
    }

    static Bundle sharedSnapshot() {
        Bundle result = new Bundle();
        result.putSerializable("settings", new HashMap<>(sp().getAll()));
        return result;
    }

    /** Secondary processes read a snapshot from the process that owns all writes. */
    static void reload() {
        if (!owner) refreshShared("snapshot", null);
    }

    @SuppressWarnings("unchecked")
    private static synchronized void refreshShared(String method, String value) {
        String before = language();
        try {
            Bundle result = app.getContentResolver().call(SharedSettingsProvider.URI, method, value, null);
            if (result == null) return;
            Object current = result.getSerializable("settings");
            if (!(current instanceof Map) || current.equals(shared)) return;
            shared = (Map<String, ?>) current;
            version++;
        } catch (RuntimeException e) {
            AppLog.w("Shared settings unavailable: " + e.getMessage());
        }
        if (!language().equals(before)) Ui.applyLanguage();
    }

    private static void settingsWritten(boolean redraw) {
        if (redraw) version++;
        app.getContentResolver().notifyChange(SharedSettingsProvider.URI, null);
    }

    private static Object fromSnapshot(String key) { return shared == null ? null : shared.get(key); }

    private static String string(String key, String fallback) {
        if (owner) return sp().getString(key, fallback);
        Object value = fromSnapshot(key);
        return value instanceof String ? (String) value : fallback;
    }

    private static int integer(String key, int fallback) {
        if (owner) return sp().getInt(key, fallback);
        Object value = fromSnapshot(key);
        return value instanceof Integer ? (Integer) value : fallback;
    }

    private static long number(String key) {
        if (owner) return sp().getLong(key, 0);
        Object value = fromSnapshot(key);
        return value instanceof Long ? (Long) value : 0;
    }

    private static boolean bool(String key, boolean fallback) {
        if (owner) return sp().getBoolean(key, fallback);
        Object value = fromSnapshot(key);
        return value instanceof Boolean ? (Boolean) value : fallback;
    }

    @SuppressWarnings("unchecked")
    private static Set<String> stringSet(String key) {
        if (owner) return new HashSet<>(sp().getStringSet(key, java.util.Collections.emptySet()));
        Object value = fromSnapshot(key);
        return value instanceof Set ? new HashSet<>((Set<String>) value) : new HashSet<>();
    }

    private static void put(String key, String value) {
        sp().edit().putString(key, value).apply();
        settingsWritten(true);
    }

    private static void put(String key, int value) {
        sp().edit().putInt(key, value).apply();
        settingsWritten(true);
    }

    private static void put(String key, boolean value) {
        sp().edit().putBoolean(key, value).apply();
        settingsWritten(true);
    }

    /**
     * Without bumping `version`: a new version makes the home screen start over (and fetch the weather
     * again). Continue Watching's lists don't need that: the home screen reads them on every return (reload).
     */
    private static void putQuietly(String key, Set<String> value) {
        sp().edit().putStringSet(key, new HashSet<>(value)).apply();
        settingsWritten(false);
    }

    // MARK: - Language and units

    /** "auto" or a language code as picked ("pt", "fr", "zh-CN"…); Ui.applyLanguage finds its catalogue. */
    static String language() {
        String v = app == null ? Config.LANGUAGE : string("language", Config.LANGUAGE);
        v = v.trim();
        return v.isEmpty() || v.equalsIgnoreCase("auto") ? "auto" : v;
    }

    static void setLanguage(String v) { put("language", v); Ui.applyLanguage(); }

    /** "auto", "C" or "F". */
    static String temperature() {
        String v = string("temperature", Config.TEMPERATURE).trim().toUpperCase(Locale.ROOT);
        return v.startsWith("F") ? "F" : v.startsWith("C") ? "C" : "auto";
    }

    static void setTemperature(String v) { put("temperature", v); }

    /** Picks per tab on the home screen: 3 (as it always was) up to Recs.MAX_CARDS. */
    static int cards() {
        return Math.max(3, Math.min(Recs.MAX_CARDS, integer("cards", 3)));
    }

    static void setCards(int n) { put("cards", n); }

    // MARK: - Picks from

    private static String offList;
    private static int offListAt = -1;

    /** The services (Recs' keys: "netflix", "prime"...) whose titles are left out of the picks, as ",a,b,". */
    private static String offServices() {
        if (offList == null || offListAt != version) {
            String saved = string("servicesOff", null);
            if (saved == null) {   // not chosen on the TV yet: what hide_services says
                StringBuilder first = new StringBuilder();
                saved = first.toString();
            }
            offList = saved.isEmpty() ? "," : "," + saved + ",";
            offListAt = version;
        }
        return offList;
    }

    static boolean serviceOff(String key) {
        return key != null && offServices().contains("," + key + ",");
    }

    static void setServiceOff(String key, boolean off) {
        String list = offServices();
        list = off ? (serviceOff(key) ? list : list + key + ",") : list.replace("," + key + ",", ",");
        put("servicesOff", list.length() > 1 ? list.substring(1, list.length() - 1) : "");
    }

    /** "auto" (dark from sunset to sunrise), "light" or "dark". */
    static String theme() {
        String v = string("theme", Config.THEME.trim());
        return v.equals("light") || v.equals("dark") ? v : "auto";
    }

    static void setTheme(String v) { put("theme", v); }

    static AppearanceColor appearanceColor() { return AppearanceColor.from(string("appearanceColor", "blue")); }

    static void setAppearanceColor(AppearanceColor color) { put("appearanceColor", color.id); }

    /** Lightweight renderer profile; it does not change the user's home content or preferences. */
    static boolean fastMode() { return bool("fastMode", false); }
    static void setFastMode(boolean on) { put("fastMode", on); }

    // MARK: - City

    static String city() { return string("city", Place.city()).trim(); }
    static String latitude() { return string("latitude", Place.latitude()); }
    static String longitude() { return string("longitude", Place.longitude()); }

    static String weatherCoordinates() {
        Map<String, ?> settings = owner ? sp().getAll() : shared;
        if (settings == null) return Place.latitude() + "," + Place.longitude();
        Object lat = settings.get("latitude"), lon = settings.get("longitude");
        return (lat instanceof String ? lat : Place.latitude()) + "," + (lon instanceof String ? lon : Place.longitude());
    }

    static void setCity(String name, String latitude, String longitude) {
        sp().edit().putString("city", name).putString("latitude", latitude).putString("longitude", longitude).apply();
        settingsWritten(true);
    }

    /** The home screen's soft click when moving and opening. */
    static boolean sounds() { return bool("sounds", true); }
    static void setSounds(boolean on) { put("sounds", on); }

    /** OK on the screensaver opens the title it shows, in its app; any other key only closes it. Off: any key closes it. */
    /** The Highlights screen was removed from the LDZ build. */
    static boolean saverWatch() { return false; }
    static void setSaverWatch(boolean on) { put("saverWatch", on); }

    // MARK: - Top of the home screen

    static final String TOP_PICKS = "picks", TOP_CONTINUE = "continue", TOP_NONE = "none";
    static final String[] TOP_CONTENT = {TOP_PICKS, TOP_CONTINUE, TOP_NONE};

    /** Legacy header mode; the TV LDZ home now always keeps its clock, date and weather. */
    /** The personalized home screen always shows its clock above the shelf. */
    static String topContent() { return TOP_NONE; }

    static void setTopContent(String v) { put("topContent", v); }

    /** Apps left out of Continue Watching (Settings), by package. */
    static Set<String> watchOff() { return stringSet("watchOff"); }
    static void setWatchOff(Set<String> packages) { putQuietly("watchOff", packages); }

    /** Single items hidden from Continue Watching (holding OK on a card), as WatchNext.hideKey. */
    static Set<String> watchHidden() { return stringSet("watchHidden"); }
    static void setWatchHidden(Set<String> keys) { putQuietly("watchHidden", keys); }

    // MARK: - Widgets

    static boolean weather() { return bool("weather", true); }
    static void setWeather(boolean on) { put("weather", on); }
    /** The weather card's forecast: "hours" (the next 6 hours) or "days" (the next 5 days). */
    static String forecast() { return "days".equals(string("forecast", "hours")) ? "days" : "hours"; }
    static void setForecast(String v) { put("forecast", v); }

    /** The Now Playing widget was removed from the LDZ build. */
    static boolean nowPlaying() { return false; }
    static void setNowPlaying(boolean on) {   // committed: the main process reads it right away to allow the listener
        sp().edit().putBoolean("nowPlaying", on).commit();
        settingsWritten(true);
    }


    /** Personal photos are the active home background after being selected or sent by Control LDZ. */
    static boolean photos() { return bool("photos", false); }
    static String selectedPhoto() { return string("selectedPhoto", ""); }
    static void setSelectedPhoto(String name) {
        String value = name == null ? "" : name;
        if (owner) put("selectedPhoto", value);
        else refreshShared("selectedPhoto", value);
    }
    static void setPhotos(boolean on) {
        if (!owner) { refreshShared("photos", Boolean.toString(on)); return; }
        SharedPreferences.Editor edit = sp().edit().putBoolean("photos", on);
        if (on) edit.putString("wallpaperMode", "photos");
        else if ("photos".equals(wallpaperMode())) edit.putString("wallpaperMode", "sunset");
        edit.apply();
        settingsWritten(true);
    }

    /** The custom home background: local landscapes, weather illustrations, rotating landscapes, or personal photos. */
    static String wallpaperMode() {
        if (bool("photos", false)) return "photos";
        String mode = string("wallpaperMode", "sunset");
        return "forest".equals(mode) || "snow".equals(mode) || "beach".equals(mode) || "weather".equals(mode)
                || "photos".equals(mode) || "rotate".equals(mode)
                ? mode : "sunset";
    }
    static void setWallpaperMode(String mode) {
        String selected = "forest".equals(mode) || "snow".equals(mode) || "beach".equals(mode)
                || "weather".equals(mode) || "photos".equals(mode) || "rotate".equals(mode) ? mode : "sunset";
        sp().edit().putString("wallpaperMode", selected).putBoolean("photos", "photos".equals(selected)).apply();
        settingsWritten(true);
    }

    /** Rotation interval for local/online landscapes, in minutes. */
    static int wallpaperRotationMinutes() {
        int value = integer("wallpaperRotationMinutes", 240);
        return value == 5 || value == 30 || value == 60 || value == 240 ? value : 240;
    }
    static long wallpaperRotationMillis() { return wallpaperRotationMinutes() * 60_000L; }
    static void setWallpaperRotationMinutes(int minutes) {
        int value = minutes == 5 || minutes == 30 || minutes == 60 ? minutes : 240;
        put("wallpaperRotationMinutes", value);
    }

    /** The home wallpaper defaults to the original softly blurred treatment. */
    static boolean wallpaperBlurred() { return bool("wallpaperBlurred", true); }
    static void setWallpaperBlurred(boolean blurred) { put("wallpaperBlurred", blurred); }

    /** Screen saver content: the home background, local landscape rotation, or the user's uploaded photos. */
    static String saverBackground() {
        String v = string("saverBackground", "selected");
        return "photos".equals(v) || "rotate".equals(v) || "weather".equals(v)
                || "sunset".equals(v) || "forest".equals(v) || "snow".equals(v) || "beach".equals(v) ? v : "selected";
    }
    static void setSaverBackground(String v) {
        put("saverBackground", "rotate".equals(v) || "photos".equals(v) || "weather".equals(v)
                || "sunset".equals(v) || "forest".equals(v) || "snow".equals(v) || "beach".equals(v) ? v : "selected");
    }


    // MARK: - Shelf

    /** Packages on the home shelf, in order; null until the user edits it (then the built-in list applies). */
    static List<String> shelf() {
        String v = string("shelf", null);
        if (v == null) return null;
        List<String> out = new ArrayList<>();
        for (String p : v.split(",")) if (!p.isEmpty()) out.add(p);
        return out;
    }

    static void setShelf(List<String> packages) {
        StringBuilder sb = new StringBuilder();
        for (String p : packages) sb.append(sb.length() == 0 ? "" : ",").append(p);
        put("shelf", sb.toString());
    }

    // MARK: - Sleep timer

    /** When the sleep timer ends (System.currentTimeMillis); SleepTimer's alarm says whether it's still on. */
    static long sleepAt() { return number("sleepAt"); }
    static long sleepElapsedAt() { return number("sleepElapsedAt"); }

    /** When it was set, in uptimeMillis (dumpsys power's clock): a TV turned off since ended it (SleepTimer.check). */
    static long sleepFrom() { return number("sleepFrom"); }

    // No version++ for the sleep settings: HomeActivity would rebuild the home screen and fetch the weather again for a
    // timer; HomeView reads what it needs on resume and every 15 s (updateSleep).
    static void setSleepAt(long at, long elapsedAt, long from) {
        sp().edit().putLong("sleepAt", at).putLong("sleepElapsedAt", elapsedAt).putLong("sleepFrom", from).apply();
        settingsWritten(false);
    }

    /** The sleep timer's minutes left on screen: over any app (SleepOverlay), or where this TV can't, on the home screen. */
    static boolean sleepShown() { return bool("sleepShown", true); }
    static void setSleepShown(boolean on) { sp().edit().putBoolean("sleepShown", on).apply(); settingsWritten(false); }

    /** Where it shows over other apps: SleepOverlay's places, the top center first. */
    static int sleepPlace() { return integer("sleepPlace", 0); }

    static void setSleepPlace(int place) { sp().edit().putInt("sleepPlace", place).apply(); settingsWritten(false); }

    // MARK: - Top buttons

    /**
     * The round buttons at the top right, in order: "live", "inputs" and/or "settings". null until the user edits
     * them (then HomeApps.TOP_DEFAULT applies); empty when they took all three off.
     */
    static List<String> topButtons() {
        String v = string("topButtons", null);
        if (v == null) return null;
        List<String> out = new ArrayList<>();
        for (String p : v.split(",")) if (!p.isEmpty()) out.add(p);
        return out;
    }

    static void setTopButtons(List<String> keys) {
        StringBuilder sb = new StringBuilder();
        for (String p : keys) sb.append(sb.length() == 0 ? "" : ",").append(p);
        put("topButtons", sb.toString());
    }

    // MARK: - Remote buttons

    private static String defaultApp(int keyCode) {
        if (RemoteKeys.HISENSE) {
            switch (keyCode) {
                case KEY_HISENSE_PRIME: return "com.amazon.amazonvideo.livingroom";
                case KEY_HISENSE_YOUTUBE: return "com.google.android.youtube.tv";
                case KEY_HISENSE_DISNEY: return "com.disney.disneyplus";
                case KEY_HISENSE_APPS: return ALL_APPS;
                case KEY_HISENSE_SETTINGS: return "com.android.tv.settings";
                default: return "";
            }
        }
        switch (keyCode) {
            case KEY_NETFLIX: case KEY_STEM_NETFLIX: return "com.netflix.ninja";
            case KEY_YOUTUBE: return "com.google.android.youtube.tv";
            case KEY_PRIME: return "com.amazon.amazonvideo.livingroom";
            case KEY_TCL_CHANNEL: return "";
            case KEY_MI: return HomeMode.PKG;   // our home screen: the remote has no other Home button
            default: return "";
        }
    }

    // The key service runs in its own small process (:keys), so that a busy home screen can never delay the TV's keys.
    // SharedPreferences are not shared between processes, so these few values live in a tiny file both processes read.
    // The service asks on every key: the values stay in memory and the file is read again only when it changes.
    private static File keysFile() {
        return new File(app.getFilesDir(), "remote-keys.txt");
    }

    private static final String[] keyApps = new String[KEYS.length];   // null = the default
    private static long keysStamp = Long.MIN_VALUE;

    /** A temporary file per process (two can start together after an update), synced before it replaces the old one. */
    private static boolean writeKeys(String text) {
        File tmp = new File(app.getFilesDir(), "remote-keys." + android.os.Process.myPid() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
        return tmp.renameTo(keysFile());
    }

    /** Choices saved before they moved to the file (in SharedPreferences) are copied there once. */
    private static void migrateKeys() {
        if (keysFile().exists()) return;
        SharedPreferences old = sp();
        boolean any = false;
        for (int key : KEYS) any |= old.contains("key" + key);
        if (!any) return;
        StringBuilder sb = new StringBuilder();
        for (int key : KEYS) sb.append(key).append('=').append(old.getString("key" + key, defaultApp(key))).append('\n');
        writeKeys(sb.toString());
    }

    /** Package the key opens ("" = nothing). */
    static String keyApp(int keyCode) {
        synchronized (keyApps) {
            File f = keysFile();
            long stamp = f.lastModified() * 31 + f.length();   // 0 without the file: every key opens its default
            if (stamp != keysStamp) {
                keysStamp = stamp;
                java.util.Arrays.fill(keyApps, null);
                if (stamp != 0) {
                    try (BufferedReader r = new BufferedReader(new FileReader(f))) {
                        String line;
                        while ((line = r.readLine()) != null) {
                            for (int i = 0; i < KEYS.length; i++) {
                                String prefix = KEYS[i] + "=";
                                if (line.startsWith(prefix)) keyApps[i] = line.substring(prefix.length());
                            }
                        }
                    } catch (IOException ignored) {
                    }
                }
            }
            for (int i = 0; i < KEYS.length; i++) if (KEYS[i] == keyCode && keyApps[i] != null) return keyApps[i];
            return defaultApp(keyCode);
        }
    }

    static void setKeyApp(int keyCode, String pkg) {
        StringBuilder sb = new StringBuilder();
        for (int key : KEYS) sb.append(key).append('=').append(key == keyCode ? pkg : keyApp(key)).append('\n');
        if (writeKeys(sb.toString())) version++;
    }
}
