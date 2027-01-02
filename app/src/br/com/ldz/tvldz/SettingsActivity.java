package br.com.ldz.tvldz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeProvider;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * TV LDZ's settings (the app's icon, "All Apps", or the gear on the home screen), in the style of Apple TV's
 * settings: the big symbol and title on the left, the list on the right with the focused row in white. "Home screen"
 * opens the TV LDZ / Original choice (with a check on the current one); the switch runs in the main process
 * (HomeMode) and this screen only asks for it and follows the state file.
 */
public class SettingsActivity extends Activity {
    private SettingsView view;
    private DreamView preview;   // "Screensaver": the screensaver right here, without changing the system setting

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (openFireHome(getIntent())) return;
        Watchdog.install(this);
        Updates.schedule(this);   // the week's update check, once (a fresh install has had no boot or update yet)
        Ui.init(this);
        SleepTimer.listen(this);   // :home may start here, from the launcher icon
        SleepTimer.check(this);
        view = new SettingsView(this);
        setContentView(view);
    }

    /**
     * Fire TV: Amazon keeps the Home button, so the app's icon opens the home screen (FireHomeActivity) directly;
     * the gear on the home screen opens these settings (no launcher category).
     */
    private boolean openFireHome(Intent intent) {
        if (!HomeMode.AMAZON || intent == null || !(intent.hasCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                || intent.hasCategory(Intent.CATEGORY_LAUNCHER)) || intent.getBooleanExtra("screensaver", false)) {
            return false;
        }
        startActivity(new Intent(this, FireHomeActivity.class));
        finish();
        return true;
    }

    @Override protected void onResume() {
        super.onResume();
        if (view == null) return;
        view.resume();
        // From ADB: am start -n br.com.ldz.tvldz/.SettingsActivity --ez screensaver true (straight to the preview).
        if (preview == null && getIntent().getBooleanExtra("screensaver", false)) {
            getIntent().removeExtra("screensaver");
            view.pause();
            showPreview();
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (openFireHome(intent)) return;
        setIntent(intent);
        if (view != null && !intent.getBooleanExtra("screensaver", false)) view.showSettingsDashboard();
    }

    @Override protected void onPause() {
        closePreview();     // before pausing the view: closing the preview resumes it (view.resume)
        if (view != null) view.pause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
    }

    /** Closing our settings returns to our home, rather than the last video app behind this task. */
    private void returnHome() {
        if (view != null && view.freeActive()) SystemSettingsActivity.returnHome(this);
        finish();
    }

    @Override public void onBackPressed() {
        returnHome();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (preview != null) {
            // Like the real screensaver: arrows, OK or Back close it (other keys go on to the system); with Watch from the
            // screensaver on, OK opens the title first.
            switch (event.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_BACK:
                    if (event.getAction() == KeyEvent.ACTION_UP) {
                        boolean ok = event.getKeyCode() == KeyEvent.KEYCODE_DPAD_CENTER || event.getKeyCode() == KeyEvent.KEYCODE_ENTER;
                        if (ok && Prefs.saverWatch()) preview.watch();
                        closePreview();
                    }
                    return true;
                default:
                    return super.dispatchKeyEvent(event);
            }
        }
        if (view.onKey(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    void showPreview() {
        preview = new DreamView(this);
        setContentView(preview);
        preview.start();
    }

    private void closePreview() {
        if (preview == null) return;
        preview.stop();
        preview = null;
        setContentView(view);
        view.resume();
    }

    static final class SettingsView extends View implements Choreographer.FrameCallback {
        private static final int MAIN = 0, HOME_CHOICE = 1, HOME_SETTINGS = 2, REMOTE_KEYS = 3, PICKER = 4, SHELF_EDIT = 5,
                POWER = 6, PICKS = 8, PICK_FROM = 9, WATCH_APPS = 10, THUMB_PICKER = 11, MAIN_INFO = 12,
                PHOTO_PICKER = 13, SPEED_TEST = 14;
        private static final float LIST_ROW_H = 68, LIST_ROW_GAP = 6;
        private static final int PICK_VISIBLE = 9;
        private static final int PHOTO_COLUMNS = 3, PHOTO_ROWS = 2;
        private static final float PHOTO_CARD_X = 548, PHOTO_CARD_W = 405, PHOTO_GAP = 27, PHOTO_INSET = 4.5f;
        private static final float PHOTO_IMAGE_H = (PHOTO_CARD_W - 2 * PHOTO_INSET) * 9 / 16,
                PHOTO_CARD_H = PHOTO_INSET + PHOTO_IMAGE_H + 54;
        private static final float LIST_X = 1000, LIST_R = 1824, LIST_TOP = 186, ROW_GAP = 8, CHOICE_H = 104;
        private static final float SETTINGS_RAIL_X = 520, SETTINGS_RAIL_W = 370, SETTINGS_ROW_TOP = 220,
                SETTINGS_ROW_PITCH = 108, SETTINGS_ROW_H = 92, SETTINGS_CATEGORY_TOP = 220, SETTINGS_CATEGORY_PITCH = 106;
        // The main app menu is a 3x3 grid; its last card opens comparison, recommendations and notices.
        private static final float MAIN_CARD_TOP = 144, MAIN_CARD_W = 258, MAIN_CARD_H = 158,
                MAIN_CARD_GAP_X = 16, MAIN_CARD_GAP_Y = 16;
        private static final int AMBER = 0xFFFFC266, INK = 0xFF1C1C1E;

        private final SettingsActivity activity;
        private final Scene scene = new Scene();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Spring[] pop = new Spring[12];
        private static final int OTHER_APPS = 5, QUICK_GUIDE = 6;
        private final Spring[] categoryPop = new Spring[7];
        private final Bitmap[] companionIcons = new Bitmap[3];
        private boolean companionIconsLoaded;
        private final List<String> appPkgs = new ArrayList<>(), appLabels = new ArrayList<>();
        // The list picker (the app of a remote button): what it shows, which one is in use, where we are.
        private final List<String> pickLabels = new ArrayList<>();
        // The shelf editor (also the top buttons' one, with editingTop): what it can hold (selected ones first, in
        // order) and the selection.
        private final List<String[]> shelfRows = new ArrayList<>();
        private boolean someServicesOff;   // is a streaming service on the TV switched off in Picks from (counted when the screen opens)
        private final List<String[]> services = new ArrayList<>();   // {key, name} of the streaming services on the TV (Picks from)
        private final List<String> shelfOrder = new ArrayList<>();
        private boolean editingTop;
        private int pickFor, pickCurrent, pickScroll;   // pickFor: the remote button (index + 1)
        private static final int PICK_CITY = 0, PICK_LANGUAGE = -1, PICK_SLEEP = -2, PICK_PLACE = -3, PICK_COLOR = -4;
        private static final AppearanceColor[] APPEARANCE_COLORS = AppearanceColor.values();
        /** Sleep Timer's pickers (PICK_SLEEP and below): their choices as {value, name}, and the value now. */
        private final List<String[]> choices = new ArrayList<>();
        private String choiceNow = "";
        private final List<String[]> cities = new ArrayList<>();
        private String cityStatus = "";
        private JSONObject updates = new JSONObject();   // Updates' file (the main process writes it), read in poll
        private long checkAskedAt, installAskedAt;       // OK on Updates, on the wall clock as the file's "at"
        private String installed = "";                   // this app's version (an update starts a new process)
        // The left brand rail is drawn as one light Canvas composition, rather than an icon card on a bitmap crop.
        private final RectF brandPanelRect = new RectF(), brandTvRect = new RectF(), brandScreenRect = new RectF();
        private final android.graphics.Path brandPanelClip = new android.graphics.Path();
        private final android.graphics.Path brandTopSweep = new android.graphics.Path();
        private final android.graphics.Path brandLowerSweep = new android.graphics.Path();
        private final android.graphics.Path brandScreenGlint = new android.graphics.Path();
        private final android.graphics.Path brandFootLeft = new android.graphics.Path();
        private final android.graphics.Path brandFootRight = new android.graphics.Path();
        private final android.graphics.Path brandStarLarge = new android.graphics.Path();
        private final android.graphics.Path brandStarSmall = new android.graphics.Path();
        private Paint brandBasePaint, brandGlowPaint, brandSweepPaint, brandSweepEdgePaint;
        private Paint brandTvBodyPaint, brandTvRimPaint, brandScreenPaint;
        private Paint brandScreenRimPaint, brandScreenGlintPaint, brandStarPaint, brandFootPaint;
        private Paint keyHeading;
        // Continue Watching apps: {package, name}, null until the background scan is done; hidden items when opened.
        private List<String[]> watchApps;
        private int watchScan, watchHiddenCount;
        private final RectF tmp = new RectF(), rowRect = new RectF(), focusBox = new RectF();
        private Paint mainCardLabel, mainCardValue;
        private JSONObject state = new JSONObject();
        private int screen = HOME_SETTINGS, focus;
        private int settingsCategory;
        private boolean settingsCategoriesFocused = true;
        private boolean thumbnailForSaver;
        private int thumbnailScroll;
        private Bitmap personalWallpaperThumb;
        private AppearanceColor appearance = Prefs.appearanceColor();
        private Bitmap[] wallpaperThumbs;
        private List<File> photoFiles = Collections.emptyList();
        private final Bitmap[] photoThumbs = new Bitmap[PHOTO_COLUMNS * PHOTO_ROWS];
        private final PhotoThumbnailLoader photoLoader = new PhotoThumbnailLoader();
        private final Path photoClip = new Path();
        private int photoScroll, photoReturnFocus;
        private boolean photoPickerForSaver;
        private Paint thumbPaint, thumbShade;
        private boolean running, okDown, backDown, wasBusy;
        private StaticLayout errorLayout;   // the last error, wrapped (rebuilt only when it changes)
        private Toast whyToast;   // why the focused option is unavailable
        private String[] whyRows;  // each row's reason, worked out once per screen (null: again on the next frame)
        private int whyScreen = -1, whyScroll = -1;
        private int sleepLeft;     // the sleep timer's minutes left, read with the state, not on every frame
        private int whyState = -1;
        private String errorShown;
        private final Spoken spoken;
        private long startedAt, lastNanos, pendingAt, lastSky;
        private int w, h;
        private float k = 1;
        private Paint title, subtitle, version, rowLabel, rowValue, rowSub, header, cellLabel, cellValue, warn, spinner, white, shadow;
        private Paint shellPaint, dividerPaint, wifiPaint, settingsHint, settingsFooter, volumeTrack, volumeFill;
        private Paint infoDescription, gaugeTitle, gaugeDetail, gaugeValue, gaugeCaption;
        private final Paint gaugeShape = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF gaugeBounds = new RectF();
        private android.graphics.Shader gaugeCardShader;
        private final android.graphics.Shader[] gaugeArcShaders = new android.graphics.Shader[3];
        private long gaugeAt, gaugeWall = -1, gaugeCpu = -1;
        private long ramTotal, ramUsed, diskTotal, diskUsed;
        private int cpuPercent = -1;
        private final SpeedTestSession speed = new SpeedTestSession();
        private TextPaint notice, rowValueFit, settingLabelFit, guideTextFit;
        private String clockText = "";
        private String versionLine = "";
        private long clockMinute = -1;
        private String[] settingLabelCache, menuSettingLabelCache, categoryLabelCache;
        private int[][] settingsRowCache;

        private final Runnable poll = new Runnable() {
            @Override public void run() {
                if (!running) return;
                long minute = System.currentTimeMillis() / 60_000L;
                if (minute != clockMinute) {
                    clockMinute = minute;
                    clockText = android.text.format.DateFormat.getTimeFormat(getContext()).format(new java.util.Date());
                }
                state = HomeMode.state(getContext());
                sleepLeft = SleepTimer.minutesLeft(getContext());
                String updatesWas = updatesValue();
                updates = Updates.state(getContext());
                if (screen == HOME_SETTINGS && homeSettingRow() == updatesRow() && !updatesWas.equals(updatesValue())) {
                    spoken.focusMoved();   // TalkBack reads the Updates row's new value
                }
                boolean nowBusy = !busyText().isEmpty();
                if (nowBusy) pendingAt = 0;
                // What can change the reasons away from a key: a switch (or the watchdog's revert) and the overlay's and the
                // listener's checks.
                int whyNow = (freeActive() ? 1 : 0) | (Capabilities.refused(getContext(), Capabilities.OVERLAY) ? 2 : 0)
                        | (Capabilities.refused(getContext(), Capabilities.LISTENER) ? 4 : 0);
                if (whyNow != whyState) whyRows = null;
                whyState = whyNow;
                // A switch just ended: TalkBack reads how it went (the newest notice).
                JSONArray notices = state.optJSONArray("notices");
                if (wasBusy && !nowBusy && notices != null && notices.length() > 0) {
                    JSONObject newest = notices.optJSONObject(0);
                    if (newest != null) announceForAccessibility(newest.optString("text"));
                }
                wasBusy = nowBusy;

                invalidate();
                handler.postDelayed(this, busy() || updating() ? 500 : 2000);
            }
        };

        SettingsView(SettingsActivity a) {
            super(a);
            activity = a;
            for (int i = 0; i < pop.length; i++) pop[i] = new Spring(0.28f, 0.85f, 0);
            for (int i = 0; i < categoryPop.length; i++) categoryPop[i] = new Spring(0.28f, 0.85f, 0);
            volumeTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
            volumeFill = new Paint(Paint.ANTI_ALIAS_FLAG);
            HomeData.Weather wx = HomeData.get(a).weather;
            Shaders.dream(scene.palette); // settings keeps the deep-blue palette at every time of day
            scene.setMotion(0.5f, 0.2f);
            scene.applyPalette();
            setFocusable(true);
            setContentDescription("TV LDZ");
            installed = Updates.installedVersion(a);
            String manufacturer = android.os.Build.MANUFACTURER.trim();
            String model = android.os.Build.MODEL.trim();
            String device = model.toLowerCase(Locale.ROOT).startsWith(manufacturer.toLowerCase(Locale.ROOT))
                    ? model : (manufacturer + " " + model).trim();
            versionLine = (installed.isEmpty() ? "" : installed + " · ")
                    + (device.isEmpty() ? "Android TV" : device);
            scanWatchApps();
            // TalkBack: one item per row, id = row + 1.
            spoken = new Spoken(this, new Spoken.Source() {
                @Override public void items(List<Integer> out) { for (int i = 1; i <= rowCount(); i++) out.add(i); }
                @Override public String text(int id) { return id >= 1 && id <= rowCount() ? rowText(id - 1) : ""; }
                @Override public boolean bounds(int id, Rect out) {
                    if (id < 1 || id > rowCount()) return false;
                    rowBox(id - 1).round(out);
                    return true;
                }
                @Override public int focused() { return focus + 1; }
                @Override public void focus(int id) {
                    if (screen == HOME_SETTINGS && homeSettingRow() == TOP_ROW && id - 1 != focus) commitWatch();
                    focus = id - 1;
                    if (screen == HOME_SETTINGS && settingsCategoriesFocused) settingsCategory = focus;
                    invalidate();
                }
                @Override public void click(int id) { activate(); }
            });
        }

        @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() {
            return spoken;
        }

        /** A row as TalkBack reads it: its name and its value, as on screen, and why where it's unavailable. */
        private String rowText(int row) {
            String why = unavailable(row);
            return why == null ? rowValueText(row) : rowValueText(row) + ", " + Ui.tr("Unavailable") + ". " + why;
        }

        private String rowValueText(int row) {
            switch (screen) {
                case MAIN: {
                    if (row == 0) {
                        String busyText = busyText();
                        String value = busy() ? (busyText.isEmpty() ? Ui.tr("Starting…") : busyText)
                                : freeActive() ? (Prefs.fastMode() ? "TV LDZ Fast" : "TV LDZ") : Ui.tr("Original");
                        return Ui.trf("Home Screen, {mode}", "mode", value);
                    }
                    String[] names = {Ui.tr("Screensaver, preview"), Ui.tr("Home Settings"), Ui.tr("Shelf"),
                            Ui.tr("Top Buttons"), Ui.tr("Remote Buttons"), Ui.tr("Sleep Timer"), Ui.tr("TV Settings"),
                            Ui.tr("More information")};
                    return row - 1 < names.length ? names[row - 1] : "";
                }
                case MAIN_INFO: return row == 0 ? Ui.tr("Speed test") : Ui.tr("Back");
                case SPEED_TEST: return row == 0 ? speedButton() + ". " + speedSummary() : Ui.tr("Back");
                case HOME_CHOICE: {
                    String name = row == 0 ? "TV LDZ, " + Ui.tr("Full glass effects and animations")
                            : row == 1 ? "TV LDZ Fast, " + Ui.tr("Black background, flat glass and no animations")
                            : Ui.tr("Original") + ", " + Ui.tr("the TV's factory home screen");
                    boolean inUse = row == 2 ? !freeActive() : freeActive() && Prefs.fastMode() == (row == 1);
                    return name + (inUse ? Ui.tr(". In use") : "") + ", " + Ui.trf("{i} of {n}", "i", row + 1, "n", 3);
                }
                case HOME_SETTINGS: {
                    if (settingsCategoriesFocused) {
                        if (row == QUICK_GUIDE) return TutorialDialog.title() + ". "
                                + TextUtils.join(" ", TutorialDialog.overview());
                        return settingCategoryLabels()[row];
                    }
                    if (settingsCategory == OTHER_APPS) return CompanionApps.APPS[row].name + ", " + CompanionApps.label(row);
                    int[] rows = settingsRows(settingsCategory);
                    int at = pickScroll + row;
                    if (at >= rows.length) return "";
                    int global = rows[at];
                    String[] labels = menuSettingLabels(), values = menuSettingValues();
                    return values[global].equals("›") ? labels[global] + ", " + Ui.tr("Open")
                            : labels[global] + ", " + values[global];
                }
                case REMOTE_KEYS:
                case PICKS:
                case POWER: {
                    boolean keys = screen == REMOTE_KEYS;
                    String[] labels = listLabels(), values = listValues();
                    int at = keys ? row : pickScroll + row;
                    return at >= labels.length ? "" : values[at].equals("›") ? labels[at] : labels[at] + ", " + values[at];   // "›" is only drawn
                }
                case THUMB_PICKER: {
                    int at = thumbnailScroll + row;
                    return thumbnailLabel(at) + (thumbnailCurrent().equals(thumbnailModes(thumbnailForSaver)[at])
                            ? Ui.tr(", selected") : "");
                }
                case PHOTO_PICKER: {
                    int at = photoScroll + row;
                    return at < photoFiles.size() ? Ui.trf("Photo {n}", "n", at + 1)
                            + (photoFiles.get(at).getName().equals(Prefs.selectedPhoto()) ? Ui.tr(", selected") : "") : "";
                }
                case PICKER: {
                    int at = pickScroll + row;
                    if (at >= pickLabels.size()) return "";
                    return pickLabels.get(at) + (at == pickCurrent ? Ui.tr(", selected") : "")
                            + ", " + Ui.trf("{i} of {n}", "i", at + 1, "n", pickLabels.size());
                }
                case PICK_FROM: {
                    int at = pickScroll + row;
                    if (at >= services.size()) return "";
                    return services.get(at)[1] + ", " + onOff(!Prefs.serviceOff(services.get(at)[0])) + ", " + Ui.trf("{i} of {n}", "i", at + 1, "n", services.size());
                }
                case WATCH_APPS: {
                    int at = pickScroll + row;
                    if (watchApps == null || at >= listSize()) return "";
                    if (at == watchApps.size()) return hiddenLabel();
                    String[] app = watchApps.get(at);
                    return app[1] + ", " + onOff(!Prefs.watchOff().contains(app[0])) + ", "
                            + Ui.trf("{i} of {n}", "i", at + 1, "n", watchApps.size());
                }
                case SHELF_EDIT: {
                    int at = pickScroll + row;
                    if (at >= shelfRows.size()) return "";
                    String[] app = shelfRows.get(at);
                    int place = shelfOrder.indexOf(app[0]);
                    if (editingTop) {
                        return app[1] + ", " + (place >= 0 ? Ui.trf("in the top buttons, place {n}", "n", place + 1)
                                : Ui.tr("not in the top buttons"));
                    }
                    return app[1] + ", " + (place >= 0 ? Ui.trf("on the shelf, place {n}", "n", place + 1)
                            : Ui.tr("not on the shelf"));
                }
                default:
                    return "";
            }
        }

        private RectF rowBox(int row) {
            float top, height;
            if (screen == MAIN) {
                float x = LIST_X + (row % 3) * (MAIN_CARD_W + MAIN_CARD_GAP_X);
                top = MAIN_CARD_TOP + (row / 3) * (MAIN_CARD_H + MAIN_CARD_GAP_Y);
                focusBox.set(x * k, top * k, (x + MAIN_CARD_W) * k, (top + MAIN_CARD_H) * k);
                return focusBox;
            } else if (screen == MAIN_INFO || screen == SPEED_TEST) {
                if (row == 0) focusBox.set(556 * k, 860 * k, 916 * k, 940 * k);
                else focusBox.set(1504 * k, 860 * k, 1824 * k, 940 * k);
                return focusBox;
            } else if (screen == PHOTO_PICKER || screen == THUMB_PICKER) {
                float gridHeight = PHOTO_ROWS * PHOTO_CARD_H + (PHOTO_ROWS - 1) * PHOTO_GAP;
                float x = (PHOTO_CARD_X + row % PHOTO_COLUMNS * (PHOTO_CARD_W + PHOTO_GAP)) * k;
                float y = h * 0.528f - gridHeight * k / 2 + row / PHOTO_COLUMNS * (PHOTO_CARD_H + PHOTO_GAP) * k;
                focusBox.set(x, y, x + PHOTO_CARD_W * k, y + PHOTO_CARD_H * k);
                return focusBox;
            } else if (screen == HOME_SETTINGS) {
                if (settingsCategoriesFocused) {
                    float x = SETTINGS_RAIL_X, y = SETTINGS_CATEGORY_TOP + row * SETTINGS_CATEGORY_PITCH;
                    focusBox.set(x * k, y * k, (x + SETTINGS_RAIL_W) * k, (y + SETTINGS_ROW_H) * k);
                } else {
                    float y = SETTINGS_ROW_TOP + row * (settingsCategory == OTHER_APPS ? 184 : SETTINGS_ROW_PITCH);
                    focusBox.set(LIST_X * k, y * k, LIST_R * k, (y + (settingsCategory == OTHER_APPS ? 164 : SETTINGS_ROW_H)) * k);
                }
                return focusBox;
            } else if (screen == HOME_CHOICE) {
                top = LIST_TOP + 20 + row * (CHOICE_H + ROW_GAP);
                height = CHOICE_H;
            } else {
                top = LIST_TOP + 20 + row * (LIST_ROW_H + LIST_ROW_GAP);
                height = LIST_ROW_H;
            }
            focusBox.set(LIST_X * k, top * k, LIST_R * k, (top + height) * k);
            return focusBox;
        }

        /** Option rows stay in the right pane even when the left category rail has focus. */
        private RectF settingsOptionBox(int row) {
            float y = SETTINGS_ROW_TOP + row * SETTINGS_ROW_PITCH;
            focusBox.set(LIST_X * k, y * k, LIST_R * k, (y + SETTINGS_ROW_H) * k);
            return focusBox;
        }

        void resume() {
            if (running) return;
            running = true;
            whyRows = null;
            startedAt = SystemClock.uptimeMillis();
            lastNanos = 0;
            handler.post(poll);
            if (watchGrantPending) handler.postDelayed(askWatch, WATCH_GRANT_MS);
            if (Prefs.fastMode()) Choreographer.getInstance().postFrameCallbackDelayed(this, 1000);
            else Choreographer.getInstance().postFrameCallback(this);
            spoken.readAgain();
            Photos.importInbox(getContext(), this::invalidate);   // photos a computer just sent
        }

        void showSettingsDashboard() {
            if (previewActive()) return;
            speed.cancel();
            screen = HOME_SETTINGS;
            settingsCategory = 0;
            settingsCategoriesFocused = true;
            focus = 0;
            pickScroll = 0;
            whyRows = null;
            invalidate();
            spoken.focusMoved();
        }

        private boolean previewActive() {
            return activity.preview != null;
        }

        void pause() {
            speed.cancel();
            resetPerformance();
            commitWatch();
            running = false;
            handler.removeCallbacks(poll);
            handler.removeCallbacks(askWatch);
            Choreographer.getInstance().removeFrameCallback(this);
        }

        @Override public void doFrame(long frameTimeNanos) {
            if (!running) return;
            boolean moving = busy();
            for (Spring s : pop) moving |= !s.settled();
            for (Spring s : categoryPop) moving |= !s.settled();
            if (moving || screen != HOME_SETTINGS && SystemClock.uptimeMillis() - lastSky >= 100) invalidate();
            if (Prefs.fastMode()) Choreographer.getInstance().postFrameCallbackDelayed(this, 1000);
            else Choreographer.getInstance().postFrameCallback(this);
        }

        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            w = width;
            h = height;
            k = w / 1920f;
            scene.setSize(w, h);
            Symbols.warm(getContext(), "sparkles", 150 * k);
            Symbols.warm(getContext(), "chevron_right", 22 * k);
            Symbols.warm(getContext(), "check", 26 * k);
            title = Ui.text(Ui.displaySemibold, 50 * k, appearance.foreground(0xFFFFFFFF));
            title.setTextAlign(Paint.Align.CENTER);
            subtitle = Ui.text(Ui.regular, 26 * k, appearance.foreground(0x99FFFFFF));
            subtitle.setTextAlign(Paint.Align.CENTER);
            version = Ui.text(Ui.regular, 22 * k, appearance.foreground(0x66FFFFFF));
            version.setTextAlign(Paint.Align.CENTER);
            rowLabel = Ui.text(Ui.medium, 30 * k, appearance.foreground(0xF2FFFFFF));
            mainCardLabel = Ui.text(Ui.semibold, 24 * k, appearance.foreground(0xF2FFFFFF));
            mainCardLabel.setTextAlign(Paint.Align.CENTER);
            mainCardValue = Ui.text(Ui.regular, 19 * k, appearance.foreground(0xB3FFFFFF));
            mainCardValue.setTextAlign(Paint.Align.CENTER);
            rowValue = Ui.text(Ui.regular, 28 * k, appearance.foreground(0x8CFFFFFF));
            rowValue.setTextAlign(Paint.Align.RIGHT);
            rowValueFit = new TextPaint(rowValue);
            settingLabelFit = new TextPaint(rowLabel);
            rowSub = Ui.text(Ui.regular, 23 * k, appearance.foreground(0x8CFFFFFF));
            header = Ui.text(Ui.semibold, 21 * k, appearance.foreground(0x73FFFFFF));
            header.setLetterSpacing(0.06f);
            settingsHint = Ui.text(Ui.regular, 22 * k, appearance.foreground(0x99FFFFFF));
            guideTextFit = new TextPaint(settingsHint);
            settingsFooter = Ui.text(Ui.regular, 20 * k, appearance.foreground(0xFF98B6D4));
            settingsFooter.setTextAlign(Paint.Align.RIGHT);
            cellLabel = Ui.text(Ui.regular, 25 * k, appearance.foreground(0xD9FFFFFF));
            cellValue = Ui.numbers(Ui.regular, 25 * k, appearance.foreground(0xD9FFFFFF));
            cellValue.setTextAlign(Paint.Align.RIGHT);
            infoDescription = Ui.text(Ui.regular, 20 * k, appearance.foreground(0x99FFFFFF));
            gaugeTitle = Ui.text(Ui.semibold, 32 * k, appearance.foreground(0xFFEAF4FF));
            gaugeDetail = Ui.text(Ui.regular, 24 * k, appearance.foreground(0xFFAAC0D6));
            gaugeValue = Ui.numbers(Ui.semibold, 55 * k, appearance.foreground(0xFFF5FBFF));
            gaugeCaption = Ui.text(Ui.medium, 26 * k, appearance.foreground(0xFFEAF4FF));
            gaugeValue.setTextAlign(Paint.Align.CENTER);
            gaugeCaption.setTextAlign(Paint.Align.CENTER);
            gaugeCardShader = new android.graphics.LinearGradient(0, 260 * k, 0, 782 * k,
                    appearance.lightSurface() ? appearance.glass : 0xFF142C45,
                    appearance.lightSurface() ? 0xFFF8FAFD : 0xFF0C1E31, android.graphics.Shader.TileMode.CLAMP);
            for (int i = 0; i < 3; i++) {
                float cx = (758 + i * 426) * k;
                gaugeArcShaders[i] = new android.graphics.LinearGradient(cx - 100 * k, 435 * k,
                        cx + 100 * k, 635 * k, 0xFF78F0E1, 0xFF38A9FF, android.graphics.Shader.TileMode.CLAMP);
            }
            warn = Ui.text(Ui.regular, 23 * k, appearance.lightSurface() ? 0xFF704100 : AMBER);
            notice = new TextPaint(Ui.text(Ui.regular, 23 * k, appearance.foreground(0xB3FFFFFF)));
            spinner = new Paint(Paint.ANTI_ALIAS_FLAG);
            spinner.setStyle(Paint.Style.STROKE);
            spinner.setStrokeCap(Paint.Cap.ROUND);
            spinner.setStrokeWidth(3.5f * k);
            white = new Paint(Paint.ANTI_ALIAS_FLAG);
            white.setColor(0xFFF5F5F7);
            shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
            shadow.setMaskFilter(new BlurMaskFilter(22 * k, BlurMaskFilter.Blur.NORMAL));
            keyHeading = Ui.text(Ui.displaySemibold, 34 * k, appearance.foreground(0xFFFFFFFF));
            shellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandBasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandSweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandSweepEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandSweepEdgePaint.setStyle(Paint.Style.STROKE);
            brandSweepEdgePaint.setStrokeWidth(1.4f * k);
            brandTvBodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandTvRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandTvRimPaint.setStyle(Paint.Style.STROKE);
            brandTvRimPaint.setStrokeWidth(4.2f * k);
            brandScreenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandScreenRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandScreenRimPaint.setStyle(Paint.Style.STROKE);
            brandScreenRimPaint.setStrokeWidth(1.5f * k);
            brandScreenGlintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandStarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandFootPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            brandFootPaint.setStyle(Paint.Style.STROKE);
            brandFootPaint.setStrokeCap(Paint.Cap.ROUND);
            brandFootPaint.setStrokeJoin(Paint.Join.ROUND);
            brandFootPaint.setStrokeWidth(7 * k);
            updateAppearanceShaders();
            brandTvBodyPaint.setShader(new android.graphics.LinearGradient(130 * k, 250 * k, 390 * k, 390 * k,
                    new int[]{0xB33CBAFF, 0xCC0D4DAB, 0xCC092D75}, null,
                    android.graphics.Shader.TileMode.CLAMP));
            brandTvRimPaint.setColor(0xC7A5F6FF);
            brandScreenPaint.setShader(new android.graphics.LinearGradient(0, 260 * k, 0, 378 * k,
                    new int[]{0xEE0A2A75, 0xDD087FD1, 0xF2092D79}, null,
                    android.graphics.Shader.TileMode.CLAMP));
            brandScreenRimPaint.setColor(0xA8D5FFFF);
            brandScreenGlintPaint.setColor(0x2BFFFFFF);
            brandStarPaint.setColor(0xFFF4FDFF);
            brandFootPaint.setColor(0xDB86EFFF);
            makeBrandStar(brandStarLarge, 22 * k);
            makeBrandStar(brandStarSmall, 12 * k);
            dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            dividerPaint.setColor(0x39486682);
            dividerPaint.setStrokeWidth(1.2f * k);
            wifiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            wifiPaint.setColor(0xFFDDEBFA);
            wifiPaint.setStyle(Paint.Style.STROKE);
            wifiPaint.setStrokeWidth(2.2f * k);
            wifiPaint.setStrokeCap(Paint.Cap.ROUND);
            clockText = android.text.format.DateFormat.getTimeFormat(getContext()).format(new java.util.Date());
            clockMinute = System.currentTimeMillis() / 60_000L;
        }

        private void updateAppearanceShaders() {
            brandBasePaint.setShader(new android.graphics.LinearGradient(0, 18 * k, 0, h - 18 * k,
                    new int[]{appearance.tint(0xFF082357, blend(appearance.surface, appearance.glass, .65f)),
                            appearance.tint(0xFF0B3D91, appearance.glass),
                            appearance.tint(0xFF092C6D, blend(appearance.surface, appearance.glass, .72f)),
                            appearance.tint(0xFF061B43, appearance.surface)}, null, android.graphics.Shader.TileMode.CLAMP));
            brandGlowPaint.setShader(new android.graphics.RadialGradient(210 * k, 320 * k, 360 * k,
                    new int[]{appearance.lightSurface() ? 0x204B7BC5 : appearance.tint(0x6631CFFF, appearance.detail),
                            appearance.tint(0x24158CFF, appearance.glass), 0x00051A48},
                    null, android.graphics.Shader.TileMode.CLAMP));
        }

        private static void makeBrandStar(android.graphics.Path path, float r) {
            path.reset();
            path.moveTo(0, -r);
            path.cubicTo(r * .12f, -r * .30f, r * .30f, -r * .12f, r, 0);
            path.cubicTo(r * .30f, r * .12f, r * .12f, r * .30f, 0, r);
            path.cubicTo(-r * .12f, r * .30f, -r * .30f, r * .12f, -r, 0);
            path.cubicTo(-r * .30f, -r * .12f, -r * .12f, -r * .30f, 0, -r);
            path.close();
        }

        /** Full-bleed glass surface, with low-contrast sweeps running from edge to edge. */
        private void drawBrandSurface(Canvas c) {
            brandPanelRect.set(28 * k, 18 * k, 492 * k, h - 18 * k);
            brandPanelClip.reset();
            brandPanelClip.addRoundRect(brandPanelRect, 38 * k, 38 * k, android.graphics.Path.Direction.CW);
            c.save();
            c.clipPath(brandPanelClip);
            c.drawRect(brandPanelRect, brandBasePaint);
            c.drawRect(brandPanelRect, brandGlowPaint);

            brandTopSweep.reset();
            brandTopSweep.moveTo(28 * k, 320 * k);
            brandTopSweep.cubicTo(150 * k, 220 * k, 300 * k, 230 * k, 492 * k, 75 * k);
            brandTopSweep.lineTo(492 * k, 238 * k);
            brandTopSweep.cubicTo(350 * k, 358 * k, 170 * k, 305 * k, 28 * k, 430 * k);
            brandTopSweep.close();
            brandSweepPaint.setColor(appearance.tint(0x1027C9FF, appearance.detail));
            c.drawPath(brandTopSweep, brandSweepPaint);
            brandSweepEdgePaint.setColor(appearance.tint(0x3D9AEFFF, appearance.focus));
            brandTopSweep.reset();
            brandTopSweep.moveTo(28 * k, 430 * k);
            brandTopSweep.cubicTo(170 * k, 305 * k, 350 * k, 358 * k, 492 * k, 238 * k);
            c.drawPath(brandTopSweep, brandSweepEdgePaint);

            brandLowerSweep.reset();
            brandLowerSweep.moveTo(28 * k, h - 225 * k);
            brandLowerSweep.cubicTo(155 * k, h - 170 * k, 310 * k, h - 95 * k, 492 * k, h - 205 * k);
            brandLowerSweep.lineTo(492 * k, h - 18 * k);
            brandLowerSweep.lineTo(28 * k, h - 18 * k);
            brandLowerSweep.close();
            brandSweepPaint.setColor(appearance.tint(0x121FA5FF, appearance.detail));
            c.drawPath(brandLowerSweep, brandSweepPaint);
            brandSweepEdgePaint.setColor(appearance.tint(0x2679CFFF, appearance.focus));
            brandLowerSweep.reset();
            brandLowerSweep.moveTo(28 * k, h - 225 * k);
            brandLowerSweep.cubicTo(155 * k, h - 170 * k, 310 * k, h - 95 * k, 492 * k, h - 205 * k);
            c.drawPath(brandLowerSweep, brandSweepEdgePaint);

            // Fine top and bottom reflections add depth without a continuously animated blur.
            brandSweepEdgePaint.setStrokeWidth(1 * k);
            brandSweepEdgePaint.setColor(appearance.tint(0x3574BFFF, appearance.focus));
            c.drawLine(72 * k, 42 * k, 420 * k, 42 * k, brandSweepEdgePaint);
            c.drawLine(72 * k, h - 42 * k, 420 * k, h - 42 * k, brandSweepEdgePaint);
            c.restore();
            brandSweepEdgePaint.setStrokeWidth(1.4f * k);
            brandSweepEdgePaint.setColor(appearance.tint(0x667DD6FF, appearance.focus));
            c.drawRoundRect(brandPanelRect, 38 * k, 38 * k, brandSweepEdgePaint);
        }

        /** Small vector TV with a luminous glass screen and the three app stars. */
        private void drawBrandTelevision(Canvas c, float cx) {
            float top = 250 * k;
            // 16:9 screen proportions, matching the wide TV mark used by the launcher icon.
            brandTvRect.set(cx - 112 * k, top, cx + 112 * k, 376 * k);
            brandScreenRect.set(brandTvRect.left + 10 * k, brandTvRect.top + 10 * k,
                    brandTvRect.right - 10 * k, brandTvRect.bottom - 10 * k);

            // Two short side feet, drawn as strokes so they remain crisp at different TV resolutions.
            brandFootLeft.reset();
            brandFootLeft.moveTo(cx - 72 * k, 378 * k);
            brandFootLeft.lineTo(cx - 91 * k, 397 * k);
            brandFootRight.reset();
            brandFootRight.moveTo(cx + 72 * k, 378 * k);
            brandFootRight.lineTo(cx + 91 * k, 397 * k);
            c.drawPath(brandFootLeft, brandFootPaint);
            c.drawPath(brandFootRight, brandFootPaint);

            brandTvBodyPaint.setColor(0xFF64DFFF);
            c.drawRoundRect(brandTvRect.left - 3 * k, brandTvRect.top - 3 * k,
                    brandTvRect.right + 3 * k, brandTvRect.bottom + 3 * k, 26 * k, 26 * k, brandTvBodyPaint);
            brandTvBodyPaint.setColor(0xB60A397F);
            c.drawRoundRect(brandTvRect, 23 * k, 23 * k, brandTvBodyPaint);
            c.drawRoundRect(brandTvRect, 23 * k, 23 * k, brandTvRimPaint);
            c.drawRoundRect(brandScreenRect, 15 * k, 15 * k, brandScreenPaint);
            c.drawRoundRect(brandScreenRect, 15 * k, 15 * k, brandScreenRimPaint);

            c.save();
            c.clipRect(brandScreenRect.left + 2 * k, brandScreenRect.top + 2 * k,
                    brandScreenRect.right - 2 * k, brandScreenRect.bottom - 2 * k);
            brandScreenGlint.reset();
            brandScreenGlint.moveTo(brandScreenRect.left, brandScreenRect.top + 12 * k);
            brandScreenGlint.cubicTo(cx - 30 * k, brandScreenRect.top + 25 * k,
                    cx + 30 * k, brandScreenRect.top + 35 * k, brandScreenRect.right, brandScreenRect.top + 8 * k);
            brandScreenGlint.lineTo(brandScreenRect.right, brandScreenRect.top + 26 * k);
            brandScreenGlint.cubicTo(cx + 35 * k, brandScreenRect.top + 48 * k,
                    cx - 34 * k, brandScreenRect.top + 28 * k, brandScreenRect.left, brandScreenRect.top + 31 * k);
            brandScreenGlint.close();
            c.drawPath(brandScreenGlint, brandScreenGlintPaint);
            c.restore();

            c.save();
            c.translate(cx, 313 * k);
            c.drawPath(brandStarLarge, brandStarPaint);
            c.restore();
            c.save();
            c.translate(cx - 35 * k, 328 * k);
            c.drawPath(brandStarSmall, brandStarPaint);
            c.restore();
            c.save();
            c.translate(cx + 37 * k, 334 * k);
            c.drawPath(brandStarSmall, brandStarPaint);
            c.restore();
        }

        /** Quiet, framed settings canvas shared by the dashboard and its inner pages. */
        private void drawSettingsShell(Canvas c) {
            shellPaint.setStyle(Paint.Style.FILL);
            shellPaint.setColor(appearance.tint(0xF00B1A2B, appearance.surface));
            c.drawRoundRect(28 * k, 18 * k, 1892 * k, h - 18 * k, 38 * k, 38 * k, shellPaint);
            shellPaint.setStyle(Paint.Style.STROKE);
            shellPaint.setStrokeWidth(1.5f * k);
            shellPaint.setColor(appearance.tint(0x663D5D7E, appearance.glass));
            c.drawRoundRect(28 * k, 18 * k, 1892 * k, h - 18 * k, 38 * k, 38 * k, shellPaint);
            drawBrandSurface(c);
            c.drawLine(492 * k, 19 * k, 492 * k, h - 19 * k, dividerPaint);
            c.drawLine(520 * k, h - 75 * k, 1824 * k, h - 75 * k, dividerPaint);

            rowValue.setTextSize(22 * k);
            rowValue.setColor(appearance.foreground(0xFFE5EEF9));
            c.drawText(clockText, 1824 * k, 136 * k, rowValue);
            rowValue.setTextSize(28 * k);
        }

        private boolean busy() {
            return !busyText().isEmpty() || (pendingAt != 0 && SystemClock.uptimeMillis() - pendingAt < 10_000);
        }

        private String busyText() {
            long at = state.optLong("busyAt"), now = SystemClock.elapsedRealtime();
            boolean stale = now < at || now - at > 10 * 60_000L;
            return stale ? "" : state.optString("busy");
        }

        private boolean freeActive() {
            return HomeMode.FREE.equals(state.optString("mode")) && !state.optBoolean("homeReverted");
        }

        private int rowCount() {
            switch (screen) {
                case MAIN: return 9;
                case MAIN_INFO:
                case SPEED_TEST: return 2;
                case HOME_CHOICE: return 3;
                case HOME_SETTINGS: return settingsCategoriesFocused ? settingCategoryLabels().length : settingsCategory == OTHER_APPS ? 3
                        : Math.min(PICK_VISIBLE, Math.max(0, settingsRows(settingsCategory).length - pickScroll));
                case THUMB_PICKER: return Math.min(photoThumbs.length, thumbnailModes(thumbnailForSaver).length - thumbnailScroll);
                case PHOTO_PICKER: return Math.min(photoThumbs.length, Math.max(0, photoFiles.size() - photoScroll));
                case PICKER: return Math.min(PICK_VISIBLE, pickLabels.size());
                case SHELF_EDIT: return Math.min(PICK_VISIBLE, shelfRows.size());
                case POWER: return powerRows().length;
                case PICKS: return picksLabels().length;
                case PICK_FROM: return Math.min(PICK_VISIBLE, services.size());
                case WATCH_APPS: return Math.min(PICK_VISIBLE, listSize());
                default: return Prefs.KEYS.length;
            }
        }

        @Override protected void onDraw(Canvas c) {
            if (w == 0) return;
            long now = System.nanoTime();
            float dt = lastNanos == 0 ? 1 / 60f : Math.min(0.05f, (now - lastNanos) / 1e9f);
            lastNanos = now;
            for (int i = 0; i < pop.length; i++) {
                pop[i].target = !settingsCategoriesFocused && i == focus && i < rowCount() ? 1 : 0;
                pop[i].step(dt, !Prefs.fastMode());
            }
            for (int i = 0; i < categoryPop.length; i++) {
                categoryPop[i].target = screen == HOME_SETTINGS && settingsCategoriesFocused && i == focus ? 1 : 0;
                categoryPop[i].step(dt, !Prefs.fastMode());
            }
            long up = SystemClock.uptimeMillis();
            float seconds = (up - startedAt) / 1000f;
            if (appearance.lightSurface() || screen == HOME_SETTINGS || screen == SPEED_TEST) {
                c.drawColor(appearance.lightSurface() ? appearance.surface : 0xFF081728);
                drawSettingsShell(c);
            } else {
                if (up - lastSky >= 100 && !Prefs.fastMode()) {
                    lastSky = up;
                    scene.advance(seconds);
                }
                scene.drawBackground(c);
                drawSettingsShell(c);
            }

            // Native text stays separate from the glass artwork and remains accessible to the existing UI.
            float cx = 260 * k;
            drawBrandTelevision(c, cx);
            c.drawText("TV LDZ", cx, 520 * k, title);
            c.drawText(Ui.tr("Settings"), cx, 574 * k, subtitle);
            c.drawText(versionLine, cx, 640 * k, version);

            if (screen != MAIN_INFO && gaugeWall >= 0) resetPerformance();
            if (screen == MAIN) drawMain(c, seconds); else if (screen == MAIN_INFO) drawMainInfo(c); else if (screen == SPEED_TEST) drawSpeedTest(c); else if (screen == HOME_CHOICE) drawChoice(c); else if (screen == PICKER) drawPicker(c); else if (screen == SHELF_EDIT) drawShelfEditor(c);
            else if (screen == THUMB_PICKER) drawThumbnailPicker(c);
            else if (screen == PHOTO_PICKER) drawPhotoPicker(c);
            else if (screen == HOME_SETTINGS) drawHomeSettingsSidebar(c);
            else if (screen == PICK_FROM) drawServices(c);
            else if (screen == WATCH_APPS) drawWatchApps(c);
            else drawList(c);
        }

        private void drawMain(Canvas c, float seconds) {
            boolean working = busy();
            String busyText = busyText();
            String mode = freeActive() ? "TV LDZ" : Ui.tr("Original");
            String[] labels = {Ui.tr("Home Screen"), Ui.tr("Screensaver"),
                    Ui.tr("Home Settings"), Ui.tr("Shelf"), Ui.tr("Top Buttons"),
                    Ui.tr("Remote Buttons"), Ui.tr("Sleep Timer"), Ui.tr("TV Settings"), Ui.tr("More information")};
            String[] symbols = {"home", "bedtime", "settings", "apps", "settings", "gamepad", "bedtime", "tv_settings", "sparkles"};
            String[] values = {working ? (busyText.isEmpty() ? Ui.tr("Starting…") : busyText) : mode,
                    Ui.tr("Preview"), "", "", "", "", "", "", Ui.tr("Open")};
            for (int i = 0; i < labels.length; i++) {
                rowRect.set(rowBox(i));
                float f = Ui.clamp(pop[i].value), radius = 22 * k;
                scene.liquid(c, rowRect, radius, appearance.lightSurface() ? appearance.glass : Config.CUSTOM_SKIN ? 0x66304466 : 0x44304466,
                        0.5f, 0, 0, 12 * k, 0.55f, 1 - 0.3f * f);
                if (f > 0.01f) {
                    tmp.set(rowRect); tmp.offset(0, 8 * k * f);
                    shadow.setColor(Ui.alpha(0xFF000000, 0.3f * f));
                    c.drawRoundRect(tmp, radius, radius, shadow);
                    white.setAlpha(Math.round(235 * f));
                    c.drawRoundRect(rowRect, radius, radius, white);
                    white.setAlpha(255);
                }
                Symbols.draw(getContext(), c, symbols[i], rowRect.centerX(), rowRect.top + 60 * k, 48 * k,
                        blend(appearance.foreground(0xB3FFFFFF), INK, f));
                mainCardLabel.setColor(f > 0.45f ? INK : appearance.foreground(0xF2FFFFFF));
                mainCardValue.setColor(f > 0.45f ? 0xFF555963 : appearance.foreground(0xB3FFFFFF));
                String label = TextUtils.ellipsize(labels[i], new TextPaint(mainCardLabel), rowRect.width() - 16 * k,
                        TextUtils.TruncateAt.END).toString();
                c.drawText(label, rowRect.centerX(), rowRect.top + 118 * k, mainCardLabel);
                if (!values[i].isEmpty()) {
                    String value = TextUtils.ellipsize(values[i], new TextPaint(mainCardValue), rowRect.width() - 16 * k,
                            TextUtils.TruncateAt.END).toString();
                    c.drawText(value, rowRect.centerX(), rowRect.top + 143 * k, mainCardValue);
                }
                Symbols.draw(getContext(), c, "chevron_right", rowRect.right - 20 * k, rowRect.top + 20 * k, 17 * k,
                        f > 0.45f ? 0xCC1C1C1E : appearance.foreground(0x88FFFFFF));
                if (f > 0.45f) {
                    white.setStyle(Paint.Style.STROKE); white.setStrokeWidth(2 * k); white.setColor(0xAAB7D7FF);
                    c.drawRoundRect(rowRect, radius, radius, white);
                    white.setStyle(Paint.Style.FILL); white.setColor(0xFFF5F5F7);
                }
            }
        }

        private void drawMainInfo(Canvas c) {
            float x = 556 * k;
            Paint heading = Ui.text(Ui.displaySemibold, 34 * k, appearance.foreground(0xFFFFFFFF));
            c.drawText(Ui.tr("More information"), x, (LIST_TOP - 24) * k, heading);
            drawPerformance(c);
            drawInfoButton(c, 0, Ui.tr("Speed test"));
            drawInfoButton(c, 1, Ui.tr("Back"));
        }

        private void drawInfoButton(Canvas c, int index, String title) {
            rowRect.set(rowBox(index));
            float focused = drawRowBackground(c, index);
            rowLabel.setColor(blend(appearance.foreground(0xF2FFFFFF), INK, focused));
            float x = rowRect.centerX() - rowLabel.measureText(title) / 2;
            c.drawText(title, x, rowRect.centerY() + Ui.halfCap(rowLabel), rowLabel);
        }

        private void leaveSpeedTest() {
            speed.cancel();
            screen = MAIN_INFO;
            focus = 0;
            invalidate();
            spoken.focusMoved();
        }

        private String speedButton() {
            if (speed.running()) return Ui.tr("Cancel");
            return speed.result() == null ? Ui.tr("Start test") : Ui.tr("Test again");
        }

        private String speedSummary() {
            InternetSpeedTest.Result speedResult = speed.result();
            if (speedResult == null) return Ui.tr("Uses Cloudflare and transfers data.");
            if ("failed".equals(speedResult.phase)) return Ui.tr("Test failed");
            return Ui.tr("Download") + " " + speedNumber(speedResult.download) + " Mbps, "
                    + Ui.tr("Upload") + " " + speedNumber(speedResult.upload) + " Mbps, "
                    + Ui.tr("Latency") + " " + (speedResult.latency < 0 ? "—" : speedResult.latency + " ms");
        }

        private String speedNumber(double value) {
            return value <= 0 ? "—" : String.format(Ui.locale(), "%.1f", value);
        }

        private String connectionType() {
            try {
                android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                        getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
                android.net.NetworkCapabilities caps = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (caps == null) return Ui.tr("No connection");
                if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
                if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
                if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) return "4G/5G";
                return Ui.tr("Unavailable");
            } catch (RuntimeException e) {
                return Ui.tr("Unavailable");
            }
        }

        private void startSpeedTest() {
            if (!speed.toggle(this::invalidate,
                    () -> announceForAccessibility(speedSummary()))) {
                Toast.makeText(getContext(), Ui.tr("Previous test is stopping. Try again in a moment."), Toast.LENGTH_SHORT).show();
                invalidate();
            }
            spoken.focusMoved();
        }

        private void drawSpeedTest(Canvas c) {
            InternetSpeedTest.Result result = speed.result();
            c.drawText(Ui.tr("Speed test"), 556 * k, (LIST_TOP - 24) * k, keyHeading);

            boolean uploading = speed.running() && result != null && "upload".equals(result.phase);
            double download = result == null ? 0 : result.download;
            double upload = result == null ? 0 : result.upload;
            double reading = uploading ? upload : download;
            float cx = 1190 * k, cy = 417 * k, r = 180 * k;
            gaugeBounds.set(cx - r, cy - r, cx + r, cy + r);
            gaugeShape.setStyle(Paint.Style.STROKE);
            gaugeShape.setStrokeCap(Paint.Cap.ROUND);
            gaugeShape.setStrokeWidth(16 * k);
            gaugeShape.setColor(appearance.lightSurface() ? 0xFFD1DCEB : 0xFF28465C);
            c.drawArc(gaugeBounds, 180, 180, false, gaugeShape);
            float fraction = (float) Math.min(1, Math.log1p(reading) / Math.log1p(1000));
            gaugeShape.setColor(appearance.lightSurface() ? appearance.focus : 0xFF48DDE9);
            if (fraction > 0) c.drawArc(gaugeBounds, 180, 180 * fraction, false, gaugeShape);
            double angle = Math.PI * (1 + fraction);
            gaugeShape.setStrokeWidth(5 * k);
            c.drawLine(cx, cy, cx + (float) Math.cos(angle) * r * .72f,
                    cy + (float) Math.sin(angle) * r * .72f, gaugeShape);
            gaugeShape.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy, 9 * k, gaugeShape);
            c.drawText(uploading ? Ui.tr("Upload") : Ui.tr("Download"), cx, 462 * k, gaugeCaption);
            c.drawText(speedNumber(reading), cx, 526 * k, gaugeValue);
            c.drawText("Mbps", cx, 561 * k, gaugeCaption);

            String latency = result == null || result.latency < 0 ? "—" : result.latency + " ms";
            drawSpeedMetric(c, 556 * k, Ui.tr("Download"), speedNumber(download) + " Mbps");
            drawSpeedMetric(c, 982 * k, Ui.tr("Upload"), speedNumber(upload) + " Mbps");
            drawSpeedMetric(c, 1408 * k, Ui.tr("Latency"), latency);

            String status = result == null ? Ui.tr("Uses Cloudflare and transfers data.")
                    : "failed".equals(result.phase) ? Ui.tr("Test failed")
                    : "partial".equals(result.phase) ? Ui.tr("Upload") + " · " + Ui.tr("Unavailable")
                    : speed.running() ? (uploading ? Ui.tr("Upload") : "download".equals(result.phase)
                    ? Ui.tr("Download") : Ui.tr("Latency")) + " · " + result.progress + "%"
                    : connectionType();
            c.drawText(status, 556 * k, 792 * k, infoDescription);
            drawInfoButton(c, 0, speedButton());
            drawInfoButton(c, 1, Ui.tr("Back"));
        }

        private void drawSpeedMetric(Canvas c, float x, String label, String value) {
            gaugeShape.setShader(gaugeCardShader);
            c.drawRoundRect(x, 610 * k, x + 416 * k, 740 * k, 18 * k, 18 * k, gaugeShape);
            gaugeShape.setShader(null);
            c.drawText(label, x + 26 * k, 661 * k, gaugeTitle);
            c.drawText(value, x + 26 * k, 706 * k, gaugeDetail);
        }

        private String settingSymbol(int row) {
            if (row == actionHomeRow()) return "home";
            if (row == actionSaverRow()) return "bedtime";
            if (row == actionSleepRow()) return "setting_clock";
            if (row == actionShelfRow()) return "setting_shelf";
            if (row == actionTopRow()) return "setting_buttons";
            if (row == actionRemoteRow()) return "setting_remote";
            if (row == actionTvSettingsRow()) return "tv_settings";
            if (row == actionInfoRow()) return "setting_info";
            if (row == actionVolumeRow()) return "setting_volume";
            if (row == actionSoundSettingsRow()) return "speaker";
            if (row == updatesRow()) return "setting_update";
            if (row == 0) return "setting_language";
            if (row == 1) return "setting_temperature";
            if (row == 2) return "clear_night";
            if (row == COLOR_ROW) return "sparkles";
            if (row == WALLPAPER_ROW) return "setting_image";
            if (row == WALLPAPER_BLUR_ROW) return "setting_sharpness";
            if (row == SAVER_BACKGROUND_ROW || row == SAVER_ROW) return "bedtime";
            if (row == PHOTOS_ROW) return "apps";
            if (row == SOUNDS_ROW) return "speaker";
            if (row == TOP_ROW) return "home";
            if (row == PICKS_ROW) return "sparkles";
            if (row == WATCH_ROW) return "play";
            if (row == WEATHER_ROW) return "cloud";
            if (row == CITY_ROW) return "setting_location";
            if (row == FORECAST_ROW) return "setting_forecast";
            if (row == PLAYING_ROW) return "play";
            return "sync";
        }

        private String categorySymbol(int category) {
            return new String[] {"home", "setting_palette", "speaker", "cloud", "settings", "apps", "setting_book"}[category];
        }

        private void drawCompanionCards(Canvas c) {
            if (!companionIconsLoaded) {
                companionIconsLoaded = true;
                for (int i = 0; i < companionIcons.length; i++) {
                    String path = "companion/" + CompanionApps.APPS[i].art;
                    try {
                        android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
                        options.inJustDecodeBounds = true;
                        try (java.io.InputStream input = getContext().getAssets().open(path)) {
                            android.graphics.BitmapFactory.decodeStream(input, null, options);
                        }
                        options.inSampleSize = 1;
                        while (options.outWidth / (options.inSampleSize * 2) >= 220 * k) options.inSampleSize *= 2;
                        options.inJustDecodeBounds = false;
                        try (java.io.InputStream input = getContext().getAssets().open(path)) {
                            companionIcons[i] = android.graphics.BitmapFactory.decodeStream(input, null, options);
                        }
                    } catch (IOException | RuntimeException e) { AppLog.w("companion icon: " + e); }
                }
            }
            Paint artwork = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            Paint name = Ui.text(Ui.semibold, 28 * k, appearance.foreground(0xFFFFFFFF));
            Paint detail = Ui.text(Ui.medium, 21 * k, appearance.foreground(0xFFB3C6DD));
            for (int i = 0; i < CompanionApps.APPS.length; i++) {
                float top = (SETTINGS_ROW_TOP + i * 184) * k;
                rowRect.set(LIST_X * k, top, LIST_R * k, top + 164 * k);
                boolean focused = !settingsCategoriesFocused && focus == i;
                shellPaint.setColor(focused ? 0xFFE7F3FA : appearance.lightSurface() ? appearance.glass : 0xB31B344F);
                c.drawRoundRect(rowRect, 20 * k, 20 * k, shellPaint);
                tmp.set(rowRect.left + 16 * k, rowRect.top + 20 * k, rowRect.left + 236 * k, rowRect.bottom - 20 * k);
                if (companionIcons[i] != null) {
                    int save = c.save();
                    android.graphics.Path clip = new android.graphics.Path();
                    clip.addRoundRect(tmp, 12 * k, 12 * k, android.graphics.Path.Direction.CW);
                    c.clipPath(clip);
                    c.drawBitmap(companionIcons[i], null, tmp, artwork);
                    c.restoreToCount(save);
                } else Symbols.draw(getContext(), c, "apps", tmp.centerX(), tmp.centerY(), 56 * k, 0xFF79CFC9);
                name.setColor(focused ? INK : appearance.foreground(0xFFFFFFFF));
                detail.setColor(focused ? 0xFF40566B : appearance.foreground(0xFFB3C6DD));
                float x = rowRect.left + 260 * k;
                c.drawText(CompanionApps.APPS[i].name, x, rowRect.top + 57 * k, name);
                c.drawText("GitHub · ludezam/" + CompanionApps.APPS[i].repo, x, rowRect.top + 91 * k, detail);
                detail.setColor(focused ? 0xFF12394D : appearance.lightSurface() ? appearance.detail : 0xFF85DBD1);
                c.drawText(TextUtils.ellipsize(CompanionApps.label(i), new TextPaint(detail), 535 * k,
                        TextUtils.TruncateAt.END).toString(), x, rowRect.top + 130 * k, detail);
            }
        }

        private void drawHomeSettingsSidebar(Canvas c) {
            String[] categories = settingCategoryLabels();
            String[] labels = menuSettingLabels(), values = menuSettingValues();
            keyHeading.setTextSize(40 * k);
            c.drawText(Ui.tr("Home Settings"), LIST_X * k, 136 * k, keyHeading);
            keyHeading.setTextSize(34 * k);

            // Left rail: categories are navigated independently from the rows on the right.
            for (int i = 0; i < categories.length; i++) {
                float x = SETTINGS_RAIL_X, y = SETTINGS_CATEGORY_TOP + i * SETTINGS_CATEGORY_PITCH;
                rowRect.set(x * k, y * k, (x + SETTINGS_RAIL_W) * k, (y + SETTINGS_ROW_H) * k);
                boolean active = i == settingsCategory, focused = settingsCategoriesFocused && i == focus;
                float cf = Ui.clamp(categoryPop[i].value);
                if (cf > 0.01f) {
                    tmp.set(rowRect); tmp.offset(0, 8 * k * cf);
                    shadow.setColor(Ui.alpha(0xFF000000, 0.3f * cf));
                    c.drawRoundRect(tmp, 17 * k, 17 * k, shadow);
                    white.setAlpha(Math.round(235 * cf));
                    c.drawRoundRect(rowRect, 17 * k, 17 * k, white);
                    white.setAlpha(255);
                } else if (active) {
                    shellPaint.setColor(appearance.lightSurface() ? appearance.glass : 0xCC183449);
                    c.drawRoundRect(rowRect, 20 * k, 20 * k, shellPaint);
                    shellPaint.setStyle(Paint.Style.STROKE);
                    shellPaint.setStrokeWidth(1.5f * k);
                    shellPaint.setColor(appearance.lightSurface() ? appearance.focus : 0xFF2E6C72);
                    c.drawRoundRect(rowRect, 20 * k, 20 * k, shellPaint);
                    shellPaint.setStyle(Paint.Style.FILL);
                }
                int ink = focused ? INK : appearance.foreground(active ? 0xFFFFFFFF : 0xD6FFFFFF);
                Symbols.draw(getContext(), c, categorySymbol(i), rowRect.left + 34 * k, rowRect.centerY(), 25 * k,
                        focused ? INK : appearance.lightSurface() ? appearance.detail : active ? 0xFF65D7CB : 0xFFAFC4DA);
                rowLabel.setColor(ink);
                rowLabel.setTextSize(22 * k);
                c.drawText(categories[i], rowRect.left + 65 * k, rowRect.centerY() + Ui.halfCap(rowLabel), rowLabel);
                rowLabel.setTextSize(30 * k);
                if (active && !focused) {
                    white.setColor(0xFF84C7FF);
                    c.drawCircle(rowRect.right - 14 * k, rowRect.centerY(), 3 * k, white);
                    white.setColor(0xFFF5F5F7);
                }
            }

            float rightX = LIST_X * k;
            keyHeading.setTextSize(34 * k);
            if (settingsCategory == OTHER_APPS) {
                drawCompanionCards(c);
                drawSettingsFooter(c);
                return;
            }
            if (settingsCategory == QUICK_GUIDE) {
                drawGuideOverview(c, rightX);
                drawSettingsFooter(c);
                return;
            }
            int[] rows = settingsRows(settingsCategory);
            int from = Math.min(pickScroll, Math.max(0, rows.length - 1));
            int count = Math.min(PICK_VISIBLE, Math.max(0, rows.length - from));
            for (int i = 0; i < count; i++) {
                int at = from + i;
                int global = rows[at];
                rowRect.set(settingsOptionBox(i));
                float f = drawRowBackground(c, i);
                boolean disabled = unavailable(i) != null || global == WATCH_ROW && watchLocked();
                int ink = disabled ? blend(0x738B8F9B, 0x738B8F9B, f) : blend(appearance.foreground(0xF2FFFFFF), INK, f);
                rowLabel.setColor(ink);
                rowValue.setColor(disabled ? blend(0x668B8F9B, 0x668B8F9B, f) : blend(appearance.foreground(0xB3FFFFFF), 0xFF515663, f));
                Symbols.draw(getContext(), c, settingSymbol(global), rowRect.left + 34 * k, rowRect.centerY(), 25 * k,
                        f > 0.45f ? INK : disabled ? appearance.foreground(0x668B8F9B) : appearance.tint(0xFF79CFC9, appearance.detail));
                float base = rowRect.centerY() + Ui.halfCap(rowLabel);
                c.drawText(TextUtils.ellipsize(labels[global], settingLabelFit, 520 * k,
                        TextUtils.TruncateAt.END).toString(), rowRect.left + 68 * k, base, rowLabel);
                String value = values[global].equals("›") ? Ui.tr("Open") : values[global];
                float right = rowRect.right - 22 * k;
                if (global == actionVolumeRow()) {
                    drawVolumeSlider(c, rowRect, f);
                    if (f < 0.01f && i < count - 1) c.drawLine(rowRect.left, rowRect.bottom + 8 * k, rowRect.right,
                            rowRect.bottom + 8 * k, dividerPaint);
                    continue;
                }
                if (values[global].equals("›")) {
                    Symbols.draw(getContext(), c, "chevron_right", right + 6 * k, rowRect.centerY(), 18 * k,
                            f > 0.45f ? INK : appearance.foreground(0xAFFFFFFF));
                }
                float room = right - rowRect.left - 70 * k - rowLabel.measureText(labels[global]);
                c.drawText(TextUtils.ellipsize(value, rowValueFit, Math.max(40 * k, room), TextUtils.TruncateAt.END).toString(),
                        right, base, rowValue);
                if (f < 0.01f && i < count - 1) c.drawLine(rowRect.left, rowRect.bottom + 8 * k, rowRect.right,
                        rowRect.bottom + 8 * k, dividerPaint);
            }
            drawSettingsFooter(c);
        }

        private void drawSettingsFooter(Canvas c) {
            String navigation = (settingsCategoriesFocused
                    ? Ui.tr("↑ ↓ categories  ·  OK opens this group")
                    : settingsCategory == OTHER_APPS
                            ? Ui.tr("← categories  ·  ↑ ↓ apps  ·  OK downloads or installs")
                            : Ui.tr("← categories  ·  ↑ ↓ options  ·  OK opens or changes"))
                    + "     ← " + Ui.tr("Back");
            c.drawText(navigation, 1824 * k, h - 25 * k, settingsFooter);
        }

        private void drawGuideOverview(Canvas c, float x) {
            String[] lines = TutorialDialog.overview();
            settingsHint.setTextSize(28 * k);
            settingsHint.setColor(appearance.foreground(0xFFE2EDF9));
            guideTextFit.set(settingsHint);
            for (int i = 0; i < lines.length; i++) {
                float y = (269 + i * 64) * k;
                c.drawCircle(x + 10 * k, y - 9 * k, 4 * k, dividerPaint);
                c.drawText(TextUtils.ellipsize(lines[i], guideTextFit, LIST_R * k - x - 34 * k,
                        TextUtils.TruncateAt.END).toString(), x + 30 * k, y, settingsHint);
            }
            settingsHint.setTextSize(22 * k);
            settingsHint.setColor(appearance.foreground(0x99FFFFFF));
        }

        /** List row: no background; focused, white with a shadow (the Apple TV focus). Returns how focused it is. */
        private float drawRowBackground(Canvas c, int i) {
            float f = Ui.clamp(pop[i].value);
            if (f > 0.01f) {
                float s = 1 + 0.02f * f;
                float cx = rowRect.centerX(), cy = rowRect.centerY();
                tmp.set(cx - rowRect.width() * s / 2, cy - rowRect.height() * s / 2, cx + rowRect.width() * s / 2, cy + rowRect.height() * s / 2);
                float r = 18 * k * s;
                tmp.offset(0, 10 * k * f);
                shadow.setColor(Ui.alpha(0xFF000000, 0.4f * f));
                c.drawRoundRect(tmp, r, r, shadow);
                tmp.offset(0, -10 * k * f);
                int highlight = appearance.controlFill(0xFFF5F5F7);
                shellPaint.setStyle(Paint.Style.FILL);
                shellPaint.setColor(Ui.alpha(highlight, f));
                c.drawRoundRect(tmp, r, r, shellPaint);
                rowRect.set(tmp);
            }
            return f;
        }

        private void resetPerformance() {
            gaugeAt = 0;
            gaugeWall = gaugeCpu = -1;
            cpuPercent = -1;
        }

        private void samplePerformance(long now) {
            if (!running || now < gaugeAt) return;
            gaugeAt = now + 2000L;
            ramTotal = diskTotal = 0L;
            try {
                android.app.ActivityManager am = (android.app.ActivityManager)
                        getContext().getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) {
                    android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
                    am.getMemoryInfo(info);
                    ramTotal = info.totalMem;
                    ramUsed = Math.max(0, Math.min(ramTotal, ramTotal - info.availMem));
                }
            } catch (RuntimeException ignored) {}
            try {
                android.os.StatFs fs = new android.os.StatFs(getContext().getFilesDir().getAbsolutePath());
                diskTotal = fs.getTotalBytes();
                diskUsed = Math.max(0, Math.min(diskTotal, diskTotal - fs.getFreeBytes()));
            } catch (RuntimeException ignored) {}
            long wall = SystemClock.elapsedRealtime();
            long cpu = android.os.Process.getElapsedCpuTime();
            int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
            cpuPercent = gaugeWall >= 0 && wall > gaugeWall && gaugeCpu >= 0 && cpu >= gaugeCpu
                    ? (int) Math.min(100L, Math.round(100.0 * (cpu - gaugeCpu) / ((wall - gaugeWall) * (double) cores))) : -1;
            gaugeWall = wall;
            gaugeCpu = cpu;
        }

        private static int usedPercent(long used, long total) {
            return total > 0 ? (int) Math.round(100.0 * used / total) : -1;
        }

        private static String formatUsed(long used, long total, String missing) {
            if (total <= 0) return missing;
            final double unit = 1024.0 * 1024.0 * 1024.0;
            return String.format(Ui.locale(), "%.1f / %.1f GB", used / unit, total / unit);
        }

        private void drawPerformance(Canvas c) {
            samplePerformance(SystemClock.uptimeMillis());
            boolean pt = "pt".equals(Ui.locale().getLanguage());
            String missing = pt ? "Indisponível" : "Unavailable";
            c.drawText(pt ? "Indicadores em tempo real · somente nesta tela" : "Live readings · only on this screen",
                    556 * k, 224 * k, infoDescription);
            drawGauge(c, 556, pt ? "Memória RAM" : "RAM", pt ? "Uso atual da TV" : "Current TV usage",
                    usedPercent(ramUsed, ramTotal), formatUsed(ramUsed, ramTotal, missing), pt ? "em uso" : "in use", missing);
            drawGauge(c, 982, pt ? "Armazenamento" : "Storage", pt ? "Volume interno do app" : "App's internal volume",
                    usedPercent(diskUsed, diskTotal), formatUsed(diskUsed, diskTotal, missing), pt ? "ocupado" : "used", missing);
            drawGauge(c, 1408, pt ? "Processador" : "Processor", pt ? "Uso deste processo do TV LDZ" : "This TV LDZ process",
                    cpuPercent, cpuPercent < 0 ? missing : (pt ? "CPU do app" : "App CPU"), pt ? "do app" : "by app", missing);
        }

        private void drawGauge(Canvas c, float left, String name, String detail, int percent, String caption,
                               String status, String missing) {
            float x = left * k, y = 260 * k, width = 404 * k, height = 522 * k;
            float cx = x + width / 2, cy = 535 * k, r = 100 * k;
            gaugeShape.setShader(gaugeCardShader);
            gaugeShape.setStyle(Paint.Style.FILL);
            c.drawRoundRect(x, y, x + width, y + height, 27 * k, 27 * k, gaugeShape);
            gaugeShape.setShader(null);
            gaugeShape.setStyle(Paint.Style.STROKE);
            gaugeShape.setColor(0xFF31526B);
            gaugeShape.setStrokeWidth(2 * k);
            c.drawRoundRect(x, y, x + width, y + height, 27 * k, 27 * k, gaugeShape);
            c.drawText(name, x + 26 * k, y + 56 * k, gaugeTitle);
            c.drawText(detail, x + 26 * k, y + 92 * k, gaugeDetail);
            gaugeShape.setStrokeWidth(17 * k);
            gaugeShape.setStrokeCap(Paint.Cap.ROUND);
            gaugeShape.setColor(0xFF2E465C);
            c.drawCircle(cx, cy, r, gaugeShape);
            if (percent > 0) {
                gaugeShape.setShader(gaugeArcShaders[(int) ((left - 556) / 426)]);
                gaugeBounds.set(cx - r, cy - r, cx + r, cy + r);
                c.drawArc(gaugeBounds, -90, 3.6f * percent, false, gaugeShape);
                gaugeShape.setShader(null);
            }
            c.drawText(percent < 0 ? "—" : percent + "%", cx, cy + 1 * k, gaugeValue);
            c.drawText(percent < 0 ? missing : status, cx, cy + 37 * k, gaugeCaption);
            c.drawText(caption, cx, 718 * k, gaugeCaption);
        }

        /** Home screen choice: TV LDZ or the original, with a check on the one in use. */
        private void drawChoice(Canvas c) {
            Paint heading = Ui.text(Ui.displaySemibold, 34 * k, appearance.foreground(0xFFFFFFFF));
            c.drawText(Ui.tr("Home Screen"), LIST_X * k + 30 * k, (LIST_TOP - 24) * k, heading);
            String[][] options = {{"TV LDZ", Ui.tr("Full glass effects and animations")},
                    {"TV LDZ Fast", Ui.tr("Black background, flat glass and no animations")},
                    {Ui.tr("Original"), Ui.tr("The TV's factory home screen")}};
            int current = freeActive() ? (Prefs.fastMode() ? 1 : 0) : 2;
            for (int i = 0; i < 3; i++) {
                float y = (LIST_TOP + 20 + i * (CHOICE_H + ROW_GAP)) * k;
                rowRect.set(LIST_X * k, y, LIST_R * k, y + CHOICE_H * k);
                float f = drawRowBackground(c, i);
                rowLabel.setColor(blend(appearance.foreground(0xF2FFFFFF), INK, f));
                rowSub.setColor(blend(appearance.foreground(0x8CFFFFFF), 0x991C1C1E, f));
                c.drawText(options[i][0], rowRect.left + 30 * k, rowRect.top + 44 * k, rowLabel);
                c.drawText(options[i][1], rowRect.left + 30 * k, rowRect.top + 80 * k, rowSub);
                if (i == current) {
                    float cw = Symbols.width(getContext(), "check", 26 * k);
                    Symbols.draw(getContext(), c, "check", rowRect.right - 30 * k - cw / 2, rowRect.centerY(), 26 * k, blend(appearance.foreground(0xFFFFFFFF), INK, f));
                }
            }
            Paint hint = Ui.text(Ui.regular, 23 * k, appearance.foreground(0x8CFFFFFF));
            c.drawText(Ui.tr("Measurements update as each home profile is used."), LIST_X * k + 30 * k,
                    (LIST_TOP + 20 + 3 * (CHOICE_H + ROW_GAP) + 20) * k, hint);
        }

        private static int blend(int a, int b, float f) {
            int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
            int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
            return (Math.round(aa + (ba - aa) * f) << 24) | (Math.round(ar + (br - ar) * f) << 16)
                    | (Math.round(ag + (bg - ag) * f) << 8) | Math.round(ab + (bb - ab) * f);
        }

        private static String versionName(Context c) {
            try {
                return "TV LDZ " + c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            } catch (android.content.pm.PackageManager.NameNotFoundException e) {
                return "TV LDZ";
            }
        }

        private int streamVolume() {
            AudioManager audio = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            return audio == null ? 0 : audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        }

        private int streamVolumeMax() {
            AudioManager audio = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            return audio == null ? 1 : Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        }

        private String volumeValue() {
            return Math.round(streamVolume() * 100f / streamVolumeMax()) + "%";
        }

        private void drawVolumeSlider(Canvas c, RectF box, float focused) {
            float right = box.right - 76 * k;
            float left = right - 190 * k;
            float cy = box.centerY();
            float fraction = Ui.clamp(streamVolume() / (float) streamVolumeMax());
            volumeTrack.setColor(focused > 0.45f ? 0x55313C4A : 0x66FFFFFF);
            volumeTrack.setStrokeWidth(7 * k);
            volumeTrack.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(left, cy, right, cy, volumeTrack);
            volumeFill.setColor(focused > 0.45f ? 0xFF1264D8 : 0xFF67D8D0);
            volumeFill.setStrokeWidth(7 * k);
            volumeFill.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(left, cy, left + (right - left) * fraction, cy, volumeFill);
            volumeFill.setStyle(Paint.Style.FILL);
            c.drawCircle(left + (right - left) * fraction, cy, 11 * k, volumeFill);
            rowValue.setColor(focused > 0.45f ? INK : appearance.foreground(0xD9FFFFFF));
            Paint.Align oldAlign = rowValue.getTextAlign();
            rowValue.setTextAlign(Paint.Align.RIGHT);
            c.drawText(volumeValue(), box.right - 22 * k, cy + Ui.halfCap(rowValue), rowValue);
            rowValue.setTextAlign(oldAlign);
        }

        boolean onKey(KeyEvent e) {
            boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
            switch (e.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (down && screen == HOME_SETTINGS && settingsCategoriesFocused) {
                        focus = Math.max(0, focus - 1); settingsCategory = focus; pickScroll = 0; whyRows = null;
                    } else if (down && screen == HOME_SETTINGS && homeSettingRow() == TOP_ROW) commitWatch();
                    if (down && screen == MAIN) moveMainGrid(0, -1);
                    else if (down && screen == PHOTO_PICKER) movePhoto(0, -1);
                    else if (down && screen == THUMB_PICKER) moveThumbnail(0, -1);
                    else if (down && screen == HOME_SETTINGS && settingsCategoriesFocused) { /* handled above */ }
                    else if (down && focus > 0) focus--;
                    else if (down && scrolling() && pickScroll > 0) pickScroll--;
                    invalidate();
                    spoken.focusMoved();
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (down && screen == HOME_SETTINGS && settingsCategoriesFocused) {
                        focus = Math.min(rowCount() - 1, focus + 1); settingsCategory = focus; pickScroll = 0; whyRows = null;
                    } else if (down && screen == HOME_SETTINGS && homeSettingRow() == TOP_ROW) commitWatch();
                    if (down && screen == MAIN) moveMainGrid(0, 1);
                    else if (down && screen == PHOTO_PICKER) movePhoto(0, 1);
                    else if (down && screen == THUMB_PICKER) moveThumbnail(0, 1);
                    else if (down && screen == HOME_SETTINGS && settingsCategoriesFocused) { /* handled above */ }
                    else if (down && focus < rowCount() - 1) focus++;
                    else if (down && scrolling() && pickScroll + rowCount() < listSize()) pickScroll++;
                    invalidate();
                    spoken.focusMoved();
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (down && screen == SHELF_EDIT) {
                        moveShelfApp(e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                    } else if (down && screen == MAIN) {
                        moveMainGrid(e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1, 0);
                    } else if (down && screen == HOME_SETTINGS) {
                        if (settingsCategoriesFocused && settingsCategory == QUICK_GUIDE
                                && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT) {
                            new TutorialDialog(activity).show();
                        } else if (settingsCategoriesFocused && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT) {
                            settingsCategoriesFocused = false; focus = 0; pickScroll = 0; whyRows = null;
                        } else if (!settingsCategoriesFocused && homeSettingRow() == actionVolumeRow()) {
                            adjust(e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                        } else if (!settingsCategoriesFocused && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT) {
                            if (homeSettingRow() == TOP_ROW) commitWatch();
                            settingsCategoriesFocused = true; focus = settingsCategory; pickScroll = 0; whyRows = null;
                        } else if (!settingsCategoriesFocused) adjust(e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                    } else if (down && (screen == MAIN_INFO || screen == SPEED_TEST)) {
                        focus = e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
                        spoken.focusMoved();
                    } else if (down && screen == PHOTO_PICKER) {
                        movePhoto(e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1, 0);
                        spoken.focusMoved();
                    } else if (down && (screen == REMOTE_KEYS || screen == POWER || screen == PICKS || screen == PICK_FROM || screen == THUMB_PICKER)) {
                        adjust(e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                    }
                    whyRows = null;   // a value or the rows' order changed: what each row needs may have too
                    invalidate();
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    if (down) {
                        if (e.getRepeatCount() == 0) okDown = true;
                    } else {
                        if (okDown && !e.isCanceled() && spoken.keyClick()) {
                            activate();
                            whyRows = null;   // the same after OK
                        }
                        okDown = false;
                    }
                    return true;
                case KeyEvent.KEYCODE_BACK:
                    if (screen == MAIN) return false;
                    if (down) {
                        if (e.getRepeatCount() == 0) backDown = true;
                    } else {
                        if (backDown && !e.isCanceled()) {
                            if (screen == PHOTO_PICKER) {
                                screen = THUMB_PICKER;
                                focus = photoReturnFocus;
                                photoFiles = Collections.emptyList();
                                clearPhotoThumbnails();
                                if (personalWallpaperThumb == null) loadPersonalWallpaperThumb();
                                backDown = false;
                                invalidate();
                                spoken.focusMoved();
                                return true;
                            } else if (screen == THUMB_PICKER) {
                                clearPersonalWallpaperThumb();
                                screen = HOME_SETTINGS;
                                focusSettingRow(thumbnailForSaver ? SAVER_BACKGROUND_ROW : WALLPAPER_ROW);
                                backDown = false;
                                invalidate();
                                spoken.focusMoved();
                                return true;
                            } else if (screen == SPEED_TEST) {
                                leaveSpeedTest();
                                backDown = false;
                                return true;
                            } else if (screen == MAIN_INFO) {
                                screen = HOME_SETTINGS;
                                focusSettingRow(actionInfoRow());
                                backDown = false;
                                invalidate();
                                spoken.focusMoved();
                                return true;
                            } else if (screen == HOME_SETTINGS) {
                                commitWatch();
                                if (!settingsCategoriesFocused) {
                                    settingsCategoriesFocused = true;
                                    focus = settingsCategory;
                                    pickScroll = 0;
                                } else activity.returnHome();
                                backDown = false;
                                invalidate();
                                spoken.focusMoved();
                                return true;
                            }
                            if (screen == PICKER && pickFor == PICK_COLOR) {
                                screen = HOME_SETTINGS;
                                focusSettingRow(COLOR_ROW);
                            } else if (screen == PICKER && pickFor <= PICK_SLEEP) {
                                focus = powerFocus(pickFor == PICK_SLEEP ? P_SLEEP : P_WHERE);
                                pickScroll = 0;   // the picker's scroll isn't this short list's
                                screen = POWER;
                            } else if (screen == PICKER && (pickFor == PICK_CITY || pickFor == PICK_LANGUAGE)) {
                                screen = HOME_SETTINGS;
                                focusSettingRow(pickFor == PICK_CITY ? CITY_ROW : 0);
                            } else if (screen == PICKER) {
                                focus = pickFor - 1;
                                screen = REMOTE_KEYS;
                            } else if (screen == PICKS) {
                                screen = HOME_SETTINGS;
                                focusSettingRow(PICKS_ROW);
                            } else if (screen == PICK_FROM) {
                                countServicesOff();
                                pickScroll = 0;   // the Picks screen has two rows
                                focus = 1;
                                screen = PICKS;
                            } else if (screen == WATCH_APPS) {
                                screen = HOME_SETTINGS;
                                focusSettingRow(WATCH_ROW);
                            } else {
                                int returnRow = screen == SHELF_EDIT ? (editingTop ? actionTopRow() : actionShelfRow())
                                        : screen == REMOTE_KEYS ? actionRemoteRow()
                                        : screen == POWER ? actionSleepRow() : actionHomeRow();
                                screen = HOME_SETTINGS;
                                focusSettingRow(returnRow);
                            }
                        }
                        backDown = false;
                    }
                    invalidate();
                    spoken.focusMoved();
                    return true;
                default:
                    return false;
            }
        }

        // MARK: - Home Settings and Remote Buttons

        private static final String[] UNITS = {"auto", "C", "F"}, THEMES = {"auto", "light", "dark"};
        /** The custom wallpaper selector is inserted after Theme only in the personalized build. */
        private static final int CUSTOM_ROW_SHIFT = Config.CUSTOM_SKIN ? 3 : 0;
        private static final int WALLPAPER_ROW = Config.CUSTOM_SKIN ? 3 : -1;
        private static final int WALLPAPER_BLUR_ROW = Config.CUSTOM_SKIN ? 4 : -1;
        private static final int SAVER_BACKGROUND_ROW = Config.CUSTOM_SKIN ? 5 : -1;
        /** Home Settings: language, temperature, theme, optional wallpaper, photos, widgets and updates. */
        private static final int PHOTOS_ROW = 3 + CUSTOM_ROW_SHIFT, SOUNDS_ROW = 4 + CUSTOM_ROW_SHIFT,
                TOP_ROW = 5 + CUSTOM_ROW_SHIFT, PICKS_ROW = 6 + CUSTOM_ROW_SHIFT, WATCH_ROW = 7 + CUSTOM_ROW_SHIFT,
                SAVER_ROW = 8 + CUSTOM_ROW_SHIFT, WEATHER_ROW = 9 + CUSTOM_ROW_SHIFT, CITY_ROW = 10 + CUSTOM_ROW_SHIFT,
                FORECAST_ROW = 11 + CUSTOM_ROW_SHIFT, PLAYING_ROW = 12 + CUSTOM_ROW_SHIFT,
                ROTATION_INTERVAL_ROW = Config.CUSTOM_SKIN ? 13 + CUSTOM_ROW_SHIFT : -1,
                COLOR_ROW = 13 + CUSTOM_ROW_SHIFT + (Config.CUSTOM_SKIN ? 1 : 0);
        private static final int[] ROTATION_INTERVALS = {5, 30, 60, 240};
        private String[] settingLabels() {
            if (settingLabelCache != null) return settingLabelCache;
            List<String> l = new ArrayList<>();
            l.add(Ui.tr("Language"));
            l.add(Ui.tr("Temperature"));
            l.add(Ui.tr("Theme"));
            if (Config.CUSTOM_SKIN) l.add(Ui.tr("Background mode"));
            if (Config.CUSTOM_SKIN) l.add(Ui.tr("Home background clarity"));
            if (Config.CUSTOM_SKIN) l.add(Ui.tr("Screensaver background"));
            l.add(Ui.tr("My Photos"));
            l.add(Ui.tr("Navigation sounds"));
            l.add(Ui.tr("Top of the screen"));
            l.add(Ui.tr("Picks"));
            l.add(Ui.tr("Continue Watching apps"));
            l.add(Ui.tr("Watch from the screensaver"));
            l.add(Ui.tr("Weather widget"));
            l.add(Ui.tr("City"));
            l.add(Ui.tr("Forecast"));
            l.add(Ui.tr("Now Playing widget"));
            if (Config.CUSTOM_SKIN) l.add(Ui.tr("Rotate landscapes"));
            l.add(Ui.tr("Accent color"));
            l.add(Ui.tr("GitHub updates"));
            settingLabelCache = l.toArray(new String[0]);
            return settingLabelCache;
        }

        /** The Updates row is the last visible system setting. */
        private int updatesRow() {
            return settingLabels().length - 1;
        }

        private int actionStart() { return settingLabels().length; }
        private int actionHomeRow() { return actionStart(); }
        private int actionSaverRow() { return actionStart() + 1; }
        private int actionShelfRow() { return actionStart() + 2; }
        private int actionTopRow() { return actionStart() + 3; }
        private int actionRemoteRow() { return actionStart() + 4; }
        private int actionSleepRow() { return actionStart() + 5; }
        private int actionTvSettingsRow() { return actionStart() + 6; }
        private int actionInfoRow() { return actionStart() + 7; }
        private int actionVolumeRow() { return actionStart() + 8; }
        private int actionSoundSettingsRow() { return actionStart() + 9; }

        private String[] menuSettingLabels() {
            if (menuSettingLabelCache != null) return menuSettingLabelCache;
            String[] base = settingLabels();
            String[] actions = {Ui.tr("Home Screen"), Ui.tr("Screensaver, preview"), Ui.tr("Shelf"),
                    Ui.tr("Top Buttons"), Ui.tr("Remote Buttons"), Ui.tr("Sleep Timer"),
                    Ui.tr("TV Settings"), Ui.tr("More information"), Ui.tr("Volume"), Ui.tr("More sound settings")};
            String[] all = new String[base.length + actions.length];
            System.arraycopy(base, 0, all, 0, base.length);
            System.arraycopy(actions, 0, all, base.length, actions.length);
            menuSettingLabelCache = all;
            return menuSettingLabelCache;
        }

        private String[] menuSettingValues() {
            String[] base = settingValues();
            String[] all = new String[base.length + 10];
            System.arraycopy(base, 0, all, 0, base.length);
            java.util.Arrays.fill(all, base.length, all.length, "›");
            all[actionHomeRow()] = freeActive() ? (Prefs.fastMode() ? "TV LDZ Fast" : "TV LDZ") : Ui.tr("Original");
            all[actionSaverRow()] = Ui.tr("Preview");
            all[actionSleepRow()] = sleepLeft == 0 ? Ui.tr("Off") : Ui.trf("{time} left", "time", SleepTimer.duration(sleepLeft));
            all[actionVolumeRow()] = volumeValue();
            return all;
        }

        private String[] settingCategoryLabels() {
            if (categoryLabelCache == null) categoryLabelCache = new String[] {
                    Ui.tr("Home screen"), Ui.tr("Appearance"), Ui.tr("Sound"), Ui.tr("Weather"), Ui.tr("System"),
                    Ui.tr("Other apps"), TutorialDialog.title()};
            return categoryLabelCache;
        }

        private int settingCategoryForRow(int row) {
            if (row >= actionHomeRow() && row <= actionRemoteRow()) return 0;
            if (row == SOUNDS_ROW || row == actionVolumeRow() || row == actionSoundSettingsRow()) return 2;
            if (row == 0) return 4; // Language follows Updates in System.
            if (row == 2 || row == COLOR_ROW || Config.CUSTOM_SKIN && (row == WALLPAPER_ROW || row == WALLPAPER_BLUR_ROW
                    || row == SAVER_BACKGROUND_ROW || row == ROTATION_INTERVAL_ROW)) return 1;
            if (row == 1 || row == WEATHER_ROW || row == CITY_ROW || row == FORECAST_ROW || row == PLAYING_ROW) return 3;
            return 4;
        }

        /** Rows removed from this personalized menu; their old preferences remain stored but are inactive. */
        private boolean settingRowVisible(int row) {
            if (row == ROTATION_INTERVAL_ROW) return "rotate".equals(Prefs.wallpaperMode());
            return row != PHOTOS_ROW && row != TOP_ROW && row != PICKS_ROW && row != WATCH_ROW
                    && row != SAVER_ROW && row != PLAYING_ROW;
        }

        private int[] settingsRows(int category) {
            if (settingsRowCache == null) {
                settingsRowCache = new int[settingCategoryLabels().length][];
                for (int group = 0; group < settingsRowCache.length; group++) {
                    List<Integer> grouped = new ArrayList<>();
                    for (int i = 0; i < menuSettingLabels().length; i++)
                        if (settingRowVisible(i) && settingCategoryForRow(i) == group) grouped.add(i);
                    if (group == 0) {
                        grouped.clear();
                        int[] order = {actionHomeRow(), actionSaverRow(), actionShelfRow(), actionTopRow(),
                                actionRemoteRow()};
                        for (int row : order) if (row >= 0 && row < menuSettingLabels().length && settingRowVisible(row)) grouped.add(row);
                    } else if (group == 1) {
                        grouped.clear();
                        int[] order = {WALLPAPER_ROW, ROTATION_INTERVAL_ROW, WALLPAPER_BLUR_ROW, SAVER_BACKGROUND_ROW, 2, COLOR_ROW};
                        for (int row : order) if (row >= 0 && row < settingLabels().length && settingRowVisible(row)) grouped.add(row);
                    } else if (group == 2) {
                        grouped.clear();
                        int[] order = {SOUNDS_ROW, actionVolumeRow(), actionSoundSettingsRow()};
                        for (int row : order) if (row >= 0 && row < menuSettingLabels().length && settingRowVisible(row)) grouped.add(row);
                    } else if (group == 3) {
                        grouped.clear();
                        int[] order = {WEATHER_ROW, CITY_ROW, FORECAST_ROW, 1};
                        for (int row : order) if (row >= 0 && row < menuSettingLabels().length && settingRowVisible(row)) grouped.add(row);
                    } else if (group == 4) {
                        grouped.clear();
                        int[] order = {updatesRow(), 0, actionSleepRow(), actionTvSettingsRow(), actionInfoRow()};
                        for (int row : order) if (row >= 0 && row < menuSettingLabels().length && settingRowVisible(row)) grouped.add(row);
                    }
                    int[] indexed = new int[grouped.size()];
                    for (int i = 0; i < indexed.length; i++) indexed[i] = grouped.get(i);
                    settingsRowCache[group] = indexed;
                }
            }
            if (category < 0 || category >= settingsRowCache.length) return new int[0];
            return settingsRowCache[category];
        }

        private void clearSettingLabelCache() {
            settingLabelCache = menuSettingLabelCache = categoryLabelCache = null;
        }

        /** The global setting index selected in the right pane, or -1 when the category rail has focus. */
        private int homeSettingRow() {
            return homeSettingRowAt(focus);
        }

        private int homeSettingRowAt(int position) {
            if (screen != HOME_SETTINGS || settingsCategoriesFocused || settingsCategory == OTHER_APPS) return -1;
            int[] rows = settingsRows(settingsCategory);
            int at = pickScroll + position;
            return at >= 0 && at < rows.length ? rows[at] : -1;
        }

        private void focusSettingRow(int globalRow) {
            settingsCategory = settingCategoryForRow(globalRow);
            settingsCategoriesFocused = false;
            pickScroll = 0;
            int[] rows = settingsRows(settingsCategory);
            focus = 0;
            while (focus < rows.length && rows[focus] != globalRow) focus++;
            if (focus >= rows.length) focus = 0;
        }

        private String[] picksLabels() {
            return new String[] {Ui.tr("Picks per tab"), Ui.tr("Picks from")};
        }

        private String[] picksValues() {
            return new String[] {String.valueOf(Prefs.cards()), someServicesOff ? Ui.tr("services|Some") : Ui.tr("services|All")};
        }

        private String[] settingValues() {
            String[] labels = settingLabels();
            String[] v = new String[labels.length];
            String lang = Prefs.language();
            v[0] = lang.equals("auto") ? Ui.tr("Automatic") : Ui.languageName(lang);
            String unit = Prefs.temperature();
            v[1] = unit.equals("C") ? "°C" : unit.equals("F") ? "°F" : Ui.tr("unit|Automatic");
            String theme = Prefs.theme();
            v[2] = theme.equals("light") ? Ui.tr("Light") : theme.equals("dark") ? Ui.tr("Dark") : Ui.tr("Automatic");
            v[COLOR_ROW] = appearance.label();
            if (Config.CUSTOM_SKIN) {
                String mode = Prefs.wallpaperMode();
                v[WALLPAPER_ROW] = Prefs.fastMode() ? Ui.tr("Black (Fast mode)") : Ui.tr("forest".equals(mode) ? "Green forest mountains"
                        : "snow".equals(mode) ? "Snowy mountains" : "beach".equals(mode) ? "Beach"
                        : "weather".equals(mode) ? "Weather and time" : "photos".equals(mode) ? Ui.trf("Photos · {n}", "n", Photos.files(getContext()).size())
                        : "rotate".equals(mode) ? "Rotate landscapes" : "Sunset landscape");
                v[WALLPAPER_BLUR_ROW] = Ui.tr(Prefs.fastMode() ? "Off (Fast mode)" : Prefs.wallpaperBlurred() ? "Blurred" : "Sharp");
                v[ROTATION_INTERVAL_ROW] = rotationIntervalLabel(Prefs.wallpaperRotationMinutes());
                String saver = Prefs.saverBackground();
                v[SAVER_BACKGROUND_ROW] = Ui.tr("rotate".equals(saver) ? "Rotate landscapes"
                        : "photos".equals(saver) ? "Photos"
                        : "weather".equals(saver) ? "Weather and time"
                        : "sunset".equals(saver) ? "Sunset landscape"
                        : "forest".equals(saver) ? "Green forest mountains"
                        : "snow".equals(saver) ? "Snowy mountains"
                        : "beach".equals(saver) ? "Beach" : "Use home background");
            }
            int photos = Photos.files(getContext()).size();
            v[PHOTOS_ROW] = photos == 0 ? Ui.tr("photos|None")
                    : Prefs.photos() ? Ui.plural("plural|one:{n} photo|other:{n} photos", photos) : Ui.tr("Off");
            v[SOUNDS_ROW] = onOff(Prefs.sounds());
            v[PICKS_ROW] = "›";   // opens its own screen: Picks per tab and Picks from
            v[SAVER_ROW] = onOff(Prefs.saverWatch());
            String top = Prefs.topContent();
            v[TOP_ROW] = top.equals(Prefs.TOP_CONTINUE) ? Ui.tr("Continue Watching")
                    : top.equals(Prefs.TOP_NONE) ? Ui.tr("Clock")
                    : Ui.tr("Picks");
            v[WATCH_ROW] = watchCount();
            v[WEATHER_ROW] = onOff(Prefs.weather());
            v[CITY_ROW] = !cityStatus.isEmpty() ? cityStatus : Prefs.city().isEmpty() ? "—" : Prefs.city();
            v[FORECAST_ROW] = Prefs.forecast().equals("days") ? Ui.tr("Next days") : Ui.tr("Next hours");
            v[PLAYING_ROW] = onOff(Prefs.nowPlaying());
            v[v.length - 1] = updatesValue();
            return v;
        }

        private static String rotationIntervalLabel(int minutes) {
            return minutes < 60 ? minutes + " min" : (minutes / 60) + " h";
        }

        /** "auto", then English and every language with a catalogue. */
        private static String[] languageChoices() {
            String[] all = Ui.languages();
            String[] v = new String[all.length + 1];
            v[0] = "auto";
            System.arraycopy(all, 0, v, 1, all.length);
            return v;
        }

        /**
         * What the focused screen's row `i` needs from the TV (Capabilities.NEED_…), or null. A new option that needs
         * something adds its line here; drawing, keys and TalkBack then treat it as unavailable where the TV lacks it.
         */
        private String need(int i) {
            switch (screen) {
                case MAIN:
                    return i == 5 ? Capabilities.NEED_REMOTE_BUTTONS : i == 6 ? Capabilities.NEED_ADB : null;
                case HOME_SETTINGS:
                    return homeSettingRowAt(i) == PLAYING_ROW ? Capabilities.NEED_LISTENER
                            : homeSettingRowAt(i) == actionRemoteRow() ? Capabilities.NEED_REMOTE_BUTTONS
                            : homeSettingRowAt(i) == actionSleepRow() ? Capabilities.NEED_ADB : null;
                case POWER: {
                    int id = powerRows()[i];
                    return id == P_WHERE ? Capabilities.NEED_OVERLAY : null;
                }
                case SHELF_EDIT: {   // only to add it: one already among the buttons can still move or go
                    String key = shelfRows.get(pickScroll + i)[0];
                    return editingTop && HomeApps.TOP_LIVE.equals(key) && !shelfOrder.contains(key) ? Capabilities.NEED_LIVE_TV : null;
                }
                default:
                    return null;
            }
        }

        /** Why row `i` can't be used here, for the person to read; null where it works. */
        private String unavailable(int i) {
            if (screen == HOME_SETTINGS && !settingsCategoriesFocused && Prefs.fastMode()
                    && (homeSettingRowAt(i) == WALLPAPER_ROW || homeSettingRowAt(i) == WALLPAPER_BLUR_ROW
                    || homeSettingRowAt(i) == ROTATION_INTERVAL_ROW)) {
                return Ui.tr("Fast uses a black background. Switch to TV LDZ to change the home wallpaper.");
            }
            int n = rowCount();
            if (i < 0 || i >= n) return null;
            if (whyRows == null || whyRows.length != n || whyScreen != screen || whyScroll != pickScroll) {
                whyRows = new String[n];
                whyScreen = screen;
                whyScroll = pickScroll;
                for (int r = 0; r < n; r++) {
                    String need = need(r);
                    whyRows[r] = need == null ? null : Capabilities.missing(getContext(), need);
                }
            }
            return whyRows[i];
        }

        /** OK on an unavailable row: a toast says why; false if it isn't unavailable. */
        private boolean tellWhy() {
            String why = unavailable(focus);
            if (whyToast != null) whyToast.cancel();
            whyToast = why == null ? null : Toast.makeText(getContext(), why, Toast.LENGTH_LONG);
            if (whyToast != null) whyToast.show();
            return why != null;
        }

        /**
         * Sleep Timer's rows, by what they set: the timer, whether it shows on screen and (where it shows over other
         * apps) where. Values are picked from lists (OK), as on the TV's own settings; ← → step them.
         */
        private static final int P_SLEEP = 0, P_SHOW = 1, P_WHERE = 2;

        private int[] powerRows() {
            return Prefs.sleepShown() ? new int[] {P_SLEEP, P_SHOW, P_WHERE} : new int[] {P_SLEEP, P_SHOW};
        }

        private int powerRow() {
            int[] rows = powerRows();
            return rows[Math.min(focus, rows.length - 1)];
        }

        private int powerFocus(int id) {
            int[] rows = powerRows();
            for (int i = 0; i < rows.length; i++) if (rows[i] == id) return i;
            return 0;
        }

        private String[] powerLabels() {
            int[] rows = powerRows();
            String[] out = new String[rows.length];
            for (int i = 0; i < rows.length; i++) {
                switch (rows[i]) {
                    case P_SLEEP: out[i] = Ui.tr("Sleep Timer"); break;
                    case P_SHOW: out[i] = Ui.tr("Show Time Left"); break;
                    default: out[i] = Ui.tr("Position");
                }
            }
            return out;
        }

        private String[] powerValues() {
            int[] rows = powerRows();
            String[] out = new String[rows.length];
            for (int i = 0; i < rows.length; i++) {
                switch (rows[i]) {
                    case P_SLEEP: out[i] = sleepLeft == 0 ? Ui.tr("Off") : Ui.trf("{time} left", "time", SleepTimer.duration(sleepLeft)); break;
                    case P_SHOW: out[i] = onOff(Prefs.sleepShown()); break;
                    default: out[i] = SleepOverlay.placeName(Prefs.sleepPlace());
                }
            }
            return out;
        }

        /** OK on a Sleep Timer row: its list of choices, or (on a switch) the other value. */
        private void activatePower() {
            Context c = getContext();
            List<String[]> list = new ArrayList<>();
            switch (powerRow()) {
                case P_SLEEP:
                    list.add(new String[] {"0", Ui.tr("Off")});
                    for (int m : new int[] {5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 240}) {
                        list.add(new String[] {String.valueOf(m), SleepTimer.duration(m)});
                    }
                    int left = SleepTimer.minutesLeft(c);
                    openChoices(PICK_SLEEP, list, String.valueOf(left));
                    return;
                case P_WHERE:
                    for (int i = 0; i < SleepOverlay.PLACES; i++) list.add(new String[] {String.valueOf(i), SleepOverlay.placeName(i)});
                    openChoices(PICK_PLACE, list, String.valueOf(Prefs.sleepPlace()));
                    return;
                default:
                    adjust(1);
            }
        }

        private void openChoices(int which, List<String[]> list, String now) {
            choices.clear();
            choices.addAll(list);
            choiceNow = now;
            openPicker(which);
        }

        /** OK in a Sleep Timer picker: applied, and back to its row. */
        private void pickPower() {
            Context c = getContext();
            String[] choice = choices.get(pickScroll + focus);
            int row = pickFor == PICK_SLEEP ? P_SLEEP : P_WHERE;
            if (pickFor == PICK_SLEEP) {
                SleepTimer.set(c, Integer.parseInt(choice[0]));
                sleepLeft = SleepTimer.minutesLeft(c);
            } else {
                Prefs.setSleepPlace(Integer.parseInt(choice[0]));
                SleepOverlay.update(c);
            }
            pickScroll = 0;
            screen = POWER;
            focus = powerFocus(row);
        }

        private String[] listLabels() {
            return screen == REMOTE_KEYS ? keyLabels() : screen == POWER ? powerLabels() : screen == PICKS ? picksLabels() : settingLabels();
        }

        private String[] listValues() {
            return screen == REMOTE_KEYS ? keyValues() : screen == POWER ? powerValues() : screen == PICKS ? picksValues() : settingValues();
        }

        private static String onOff(boolean on) {
            return on ? Ui.tr("On") : Ui.tr("Off");
        }

        private String[] keyLabels() {
            if (RemoteKeys.HISENSE) return new String[] {Ui.tr("Prime Video button"), Ui.tr("YouTube button"),
                    Ui.tr("Disney+ button"), Ui.tr("All Apps button"), Ui.tr("Settings button"), Ui.tr("Profile button")};
            if (RemoteKeys.STEM_NETFLIX) return new String[] {Ui.tr("Netflix button")};
            if (RemoteKeys.KTC) return new String[] {Ui.tr("Tabii button")};
            if (RemoteKeys.XIAOMI_PATCHWALL_ONLY) return new String[] {Ui.tr("PatchWall button")};
            if (RemoteKeys.XIAOMI) return new String[] {Ui.tr("Mi button"), Ui.tr("YouTube button"), Ui.tr("PatchWall button"),
                    Ui.tr("Okko button"), Ui.tr("VK button"), Ui.tr("Rutube button"), Ui.tr("KION button"),
                    Ui.tr("Wink button"), Ui.tr("IVI button")};
            if (RemoteKeys.SONY) return new String[] {Ui.tr("BRAVIA CORE button"),
                    Ui.tr("Netflix button"), Ui.tr("Disney+ button"),
                    Ui.tr("Prime Video button"), Ui.tr("YouTube button"),
                    Ui.tr("Crunchyroll button"), Ui.tr("Google Play button")};
            return new String[] {Ui.tr("Netflix button"), Ui.tr("YouTube button"),
                    Ui.tr("Prime Video button"), Ui.tr("TCL Channel button")};
        }

        private String[] keyValues() {
            String[] v = new String[Prefs.KEYS.length];
            for (int i = 0; i < v.length; i++) {
                int at = appPkgs.indexOf(Prefs.keyApp(Prefs.KEYS[i]));
                v[i] = at >= 0 ? appLabels.get(at) : Ui.tr("Not installed");
            }
            return v;
        }

        /** Installed TV apps, by name, after "Nothing": what a remote button can open. */
        private void loadApps() {
            List<String[]> found = new ArrayList<>();
            for (String[] app : HomeApps.launchable(getContext())) {
                if (!app[0].equals(getContext().getPackageName())) found.add(app);
            }
            Collections.sort(found, (a, b) -> a[1].toLowerCase(Locale.ROOT).compareTo(b[1].toLowerCase(Locale.ROOT)));
            appPkgs.clear();
            appLabels.clear();
            appPkgs.add("");
            // On Sony and Xiaomi, "nothing" leaves the key to the TV, which opens its usual app.
            appLabels.add(RemoteKeys.SONY ? Ui.tr("Sony default") : RemoteKeys.XIAOMI ? Ui.tr("Xiaomi default") : Ui.tr("Nothing"));
            // On Xiaomi the Mi button is the remote's Home button: it can open this home screen.
            if (RemoteKeys.XIAOMI) {
                appPkgs.add(HomeMode.PKG);
                appLabels.add("TV LDZ");
            }
            if (RemoteKeys.HISENSE) {
                appPkgs.add(Prefs.ALL_APPS);
                appLabels.add(Ui.tr("All Apps"));
            }
            for (String[] f : found) {
                appPkgs.add(f[0]);
                appLabels.add(f[1]);
            }
        }

        /** Changes the focused row's value one step (OK and → go forward, ← goes back). */
        private void adjust(int dir) {
            if (screen == HOME_SETTINGS && settingsCategory == OTHER_APPS) return;
            // Refused or without TV LDZ mode, Now Playing can still be turned off (and the refusal is then forgotten).
            boolean turnOff = screen == HOME_SETTINGS && homeSettingRow() == PLAYING_ROW && Prefs.nowPlaying();
            if (unavailable(focus) != null && !turnOff) return;
            if (screen == PICKS) {
                if (focus == 0) {
                    int n = Prefs.cards() - 3, span = Recs.MAX_CARDS - 3 + 1;
                    Prefs.setCards(3 + (n + dir + span) % span);
                }
                return;
            }
            if (screen == POWER) {
                int row = powerRow();
                if (row == P_SLEEP) {
                    SleepTimer.step(getContext(), dir);
                    sleepLeft = SleepTimer.minutesLeft(getContext());
                } else if (row == P_SHOW) {
                    Prefs.setSleepShown(!Prefs.sleepShown());
                    SleepOverlay.update(getContext());
                } else if (row == P_WHERE) {
                    Prefs.setSleepPlace((Prefs.sleepPlace() + dir + SleepOverlay.PLACES) % SleepOverlay.PLACES);
                    SleepOverlay.update(getContext());
                }
                focus = powerFocus(row);   // rows come and go with the switches above them
                return;
            }
            if (screen == PICK_FROM) {
                toggleService();
                return;
            }
            if (screen == REMOTE_KEYS) {
                int n = appPkgs.size();
                int at = appPkgs.indexOf(Prefs.keyApp(Prefs.KEYS[focus]));
                int next = at < 0 ? (dir > 0 ? 0 : n - 1) : (at + dir + n) % n;
                Prefs.setKeyApp(Prefs.KEYS[focus], appPkgs.get(next));
                HomeMode.ensureRemoteService(getContext(), 3_000);   // all on Nothing: the service goes off
                return;
            }
            int row = screen == HOME_SETTINGS ? homeSettingRow() : pickScroll + focus;
            if (screen == HOME_SETTINGS && row == actionVolumeRow()) {
                AudioManager audio = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
                if (audio != null) {
                    int next = Math.max(0, Math.min(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                            audio.getStreamVolume(AudioManager.STREAM_MUSIC) + dir));
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0);
                    spoken.focusMoved();
                }
                return;
            }
            if (screen == THUMB_PICKER) { moveThumbnail(dir, 0); spoken.focusMoved(); return; }
            if (screen == HOME_SETTINGS && row == COLOR_ROW) { openPicker(PICK_COLOR); spoken.focusMoved(); return; }
            if (screen == HOME_SETTINGS && Config.CUSTOM_SKIN && (row == WALLPAPER_ROW || row == SAVER_BACKGROUND_ROW)) {
                openThumbnailPicker(row == SAVER_BACKGROUND_ROW);
                return;
            }
            if (screen == HOME_SETTINGS && Config.CUSTOM_SKIN && row == WALLPAPER_BLUR_ROW) {
                Prefs.setWallpaperBlurred(!Prefs.wallpaperBlurred());
                invalidate();
                spoken.focusMoved();
                return;
            }
            switch (row) {
                case 0: break;   // OK opens the language picker.
                case 1: {
                    int at = java.util.Arrays.asList(UNITS).indexOf(Prefs.temperature());
                    Prefs.setTemperature(UNITS[(at + dir + UNITS.length) % UNITS.length]);
                    break;
                }
                case 2: {
                    int at = java.util.Arrays.asList(THEMES).indexOf(Prefs.theme());
                    Prefs.setTheme(THEMES[(at + dir + THEMES.length) % THEMES.length]);
                    SleepOverlay.update(getContext());   // the pill's glass follows
                    break;
                }
                case ROTATION_INTERVAL_ROW: {
                    int at = java.util.Arrays.binarySearch(ROTATION_INTERVALS, Prefs.wallpaperRotationMinutes());
                    if (at < 0) at = ROTATION_INTERVALS.length - 1;
                    Prefs.setWallpaperRotationMinutes(ROTATION_INTERVALS[(at + dir + ROTATION_INTERVALS.length) % ROTATION_INTERVALS.length]);
                    break;
                }
                case PHOTOS_ROW:
                    if (Photos.files(getContext()).isEmpty()) return;
                    Prefs.setPhotos(!Prefs.photos());
                    return;
                case SOUNDS_ROW: Prefs.setSounds(!Prefs.sounds()); break;
                case PICKS_ROW: return;
                case SAVER_ROW: Prefs.setSaverWatch(!Prefs.saverWatch()); break;
                case TOP_ROW: {
                    int at = java.util.Arrays.asList(Prefs.TOP_CONTENT).indexOf(Prefs.topContent());
                    String next = Prefs.TOP_CONTENT[(at + dir + Prefs.TOP_CONTENT.length) % Prefs.TOP_CONTENT.length];
                    Prefs.setTopContent(next);
                    handler.removeCallbacks(askWatch);
                    watchGrantPending = false;
                    watchPickPending = true;
                    break;
                }
                case WATCH_ROW: return;   // a list of its own (OK)
                case WEATHER_ROW: Prefs.setWeather(!Prefs.weather()); break;
                case CITY_ROW: return;
                case FORECAST_ROW:   // both are in memory: nothing to fetch
                    Prefs.setForecast(Prefs.forecast().equals("days") ? "hours" : "days");
                    return;
                case PLAYING_ROW:   // the listener follows the widget: allowed while it's on, taken back when it goes off
                    Prefs.setNowPlaying(!Prefs.nowPlaying());
                    HomeMode.nowPlayingAccess(getContext());
                    break;
                default: return;   // key and Updates act on OK only
            }
            HomeData.get(getContext()).settingsChanged();
        }

        private void askCity() {
            if (Ui.tr("Searching…").equals(cityStatus)) return;
            EditText field = new EditText(activity);
            field.setSingleLine(true);
            field.setHint(Ui.tr("Type the city's name"));
            field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            AlertDialog dialog = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(Ui.tr("City"))
                    .setView(field)
                    .setPositiveButton(Ui.tr("Search"), (d, which) -> searchCity(field.getText().toString()))
                    .setNegativeButton(Ui.tr("Cancel"), null)
                    .create();
            field.setOnEditorActionListener((v, action, event) -> {
                dialog.dismiss();
                searchCity(field.getText().toString());
                return true;
            });
            dialog.show();
        }

        // MARK: - Updates (GitHub's releases)

        /**
         * OK on Updates: check or install while this TV settings activity is in the foreground. Some TV vendors (TCL
         * included) block JobService starts unless a separate vendor auto-start permission is enabled. Running this
         * user-requested work here avoids that vendor restriction; the periodic background check remains a job.
         */
        private void updateNow() {
            Context c = getContext();
            updates = Updates.state(c);
            long now = System.currentTimeMillis();
            if (Updates.ready(updates, installed)) {
                if (now - installAskedAt < 5000) return;   // Android's installer is on its way
                installAskedAt = now;
                ModeJob.cancel(c, ModeJob.INSTALL);
                new Thread(() -> Updates.install(c), "free-my-tv-update-install").start();
            } else {
                if (Updates.busy(updates) || checkAsked()) return;
                checkAskedAt = now;
                ModeJob.cancel(c, ModeJob.UPDATE);
                new Thread(() -> Updates.check(c), "free-my-tv-update-check").start();
            }
            handler.removeCallbacks(poll);
            handler.postDelayed(poll, 500);
            invalidate();
            spoken.focusMoved();
        }

        /** OK asked for a check that hasn't started yet (the job writes "checking" as it starts). */
        private boolean checkAsked() {
            long now = System.currentTimeMillis();
            return now - checkAskedAt < 10_000 && updates.optLong("at") < checkAskedAt;
        }

        /** The Updates row: what the last check found, or "Checking…" from OK until the check starts. */
        private String updatesValue() {
            return checkAsked() ? Ui.tr("Checking…") : Updates.summary(updates, installed);
        }

        /** A check or an install on its way or under way: poll reads the file more often. */
        private boolean updating() {
            return Updates.busy(updates) || System.currentTimeMillis() - Math.max(checkAskedAt, installAskedAt) < 10_000;
        }

        // MARK: - My Photos (sent from a computer: tools/photos.py)

        /** OK on My Photos: asks, then deletes them all. */
        private void askRemovePhotos() {
            int n = Photos.files(getContext()).size();
            if (n == 0) return;
            AlertDialog dialog = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(Ui.plural("plural|one:Remove {n} photo?|other:Remove {n} photos?", n))
                    .setPositiveButton(Ui.tr("Remove"), (d, which) -> {
                        Photos.removeAll(getContext());
                        invalidate();
                        spoken.focusMoved();
                    })
                    .setNegativeButton(Ui.tr("Cancel"), null)
                    .show();
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();   // one stray OK keeps them
        }

        private void searchCity(String name) {
            if (name.trim().isEmpty()) return;
            cityStatus = Ui.tr("Searching…");
            invalidate();
            new Thread(() -> {
                List<String[]> found;
                String error;
                try {
                    found = HomeData.findCity(name);
                    error = found.isEmpty() ? Ui.tr("No city with that name.") : "";
                } catch (Exception e) {
                    found = new ArrayList<>();
                    error = Ui.trf("Couldn't search now: {error}", "error", e.getMessage());
                    AppLog.w("city search: " + e.getMessage());
                }
                List<String[]> result = found;
                String message = error;
                handler.post(() -> {
                    cityStatus = message;
                    if (!result.isEmpty() && screen == HOME_SETTINGS) {
                        cities.clear();
                        cities.addAll(result);
                        openPicker(PICK_CITY);
                        spoken.focusMoved();
                    }
                    invalidate();
                    if (!message.isEmpty()) handler.postDelayed(() -> { cityStatus = ""; invalidate(); }, 4000);
                });
            }).start();
        }

        private boolean scrolling() {
            return screen == PICKER || screen == SHELF_EDIT || screen == HOME_SETTINGS || screen == PICK_FROM || screen == WATCH_APPS;
        }

        private int listSize() {
            if (screen == WATCH_APPS) return watchApps == null ? 0 : watchApps.size() + (watchHiddenCount > 0 ? 1 : 0);
            return screen == SHELF_EDIT ? shelfRows.size() : screen == HOME_SETTINGS ? settingsRows(settingsCategory).length : screen == PICK_FROM ? services.size() : pickLabels.size();
        }

        // MARK: - Continue Watching apps

        /** How long the ADB grant gets before Android's permission dialog asks instead. */
        private static final long WATCH_GRANT_MS = 10_000;

        private final Runnable askWatch = this::askWatch;
        private boolean watchPickPending, watchGrantPending;

        /** Stepping through the values only saves them: leaving the row with Continue Watching on asks for the permission. */
        private void commitWatch() {
            if (!watchPickPending) return;
            watchPickPending = false;
            handler.removeCallbacks(askWatch);
            if (Prefs.topContent().equals(Prefs.TOP_CONTINUE) && !WatchNext.allowed(getContext())) {
                HomeMode.requestWatchGrant(getContext());
                watchGrantPending = true;
                handler.postDelayed(askWatch, WATCH_GRANT_MS);
            }
        }

        /** The ADB grant didn't come through (yet): Android's own permission dialog asks instead. */
        private void askWatch() {
            if (!running) return;
            watchGrantPending = false;
            if (Prefs.topContent().equals(Prefs.TOP_CONTINUE) && !WatchNext.allowed(getContext())) {
                activity.requestPermissions(new String[] {WatchNext.PERMISSION}, 1);
            }
        }

        private boolean watchLocked() {
            return !Prefs.topContent().equals(Prefs.TOP_CONTINUE);
        }

        /** Looks for the apps that can feed Continue Watching, in the background (only here, never on the home screen). */
        private void scanWatchApps() {
            final int scan = ++watchScan;
            final Context c = getContext().getApplicationContext();
            new Thread(() -> {
                final List<String[]> found = WatchNext.sources(c);
                handler.post(() -> {
                    if (scan != watchScan) return;
                    watchApps = found;
                    if (screen == WATCH_APPS) {
                        pickScroll = 0;
                        focus = 0;
                        spoken.focusMoved();
                    }
                    invalidate();
                });
            }, "watch-apps").start();
        }

        /** "5 of 7": the apps on, of those found. */
        private String watchCount() {
            if (watchApps == null) return "…";
            Set<String> off = Prefs.watchOff();
            int on = 0;
            for (String[] app : watchApps) if (!off.contains(app[0])) on++;
            return Ui.trf("{on} of {total}", "on", on, "total", watchApps.size());
        }

        private String hiddenLabel() {
            return Ui.trf("Show hidden items ({n})", "n", watchHiddenCount);
        }

        private void openWatchApps() {
            watchHiddenCount = Prefs.watchHidden().size();
            pickScroll = 0;
            focus = 0;
            screen = WATCH_APPS;
        }

        /** OK: an app on or off, or the hidden items back. */
        private void toggleWatchApp() {
            int at = pickScroll + focus;
            if (watchApps == null || at >= listSize()) return;
            if (at == watchApps.size()) {
                Prefs.setWatchHidden(new HashSet<>());
                watchHiddenCount = 0;
                int size = listSize();
                if (pickScroll > 0 && pickScroll + PICK_VISIBLE > size) pickScroll = Math.max(0, size - PICK_VISIBLE);
                focus = Math.max(0, Math.min(size - pickScroll, PICK_VISIBLE) - 1);
                announceForAccessibility(Ui.tr("Hidden items are back"));
                spoken.focusMoved();
                return;
            }
            Set<String> off = Prefs.watchOff();
            String pkg = watchApps.get(at)[0];
            if (!off.remove(pkg)) off.add(pkg);
            Prefs.setWatchOff(off);
            spoken.focusMoved();
        }

        private void drawWatchApps(Canvas c) {
            Paint heading = Ui.text(Ui.displaySemibold, 34 * k, appearance.foreground(0xFFFFFFFF));
            c.drawText(Ui.tr("Continue Watching apps"),
                    LIST_X * k + 30 * k, (LIST_TOP - 24) * k, heading);
            Paint hint = Ui.text(Ui.regular, 23 * k, appearance.foreground(0x8CFFFFFF));
            if (watchApps == null || watchApps.isEmpty() && watchHiddenCount == 0) {
                c.drawText(watchApps == null ? Ui.tr("Looking for the apps…")
                        : Ui.tr("No app on this TV shares what you watch."), LIST_X * k + 30 * k, (LIST_TOP + 56) * k, hint);
                return;
            }
            Set<String> off = Prefs.watchOff();
            int rows = rowCount();
            for (int i = 0; i < rows; i++) {
                int at = pickScroll + i;
                boolean hiddenRow = at == watchApps.size();
                boolean on = hiddenRow || !off.contains(watchApps.get(at)[0]);
                float y = (LIST_TOP + 20 + i * (LIST_ROW_H + LIST_ROW_GAP)) * k;
                rowRect.set(LIST_X * k, y, LIST_R * k, y + LIST_ROW_H * k);
                float f = drawRowBackground(c, i);
                rowLabel.setColor(blend(appearance.foreground(on ? 0xF2FFFFFF : 0x80FFFFFF), on ? INK : 0x801C1C1E, f));
                rowValue.setColor(blend(appearance.foreground(0xB3FFFFFF), 0xB31C1C1E, f));
                float base = rowRect.centerY() + Ui.halfCap(rowLabel);
                String label = hiddenRow ? hiddenLabel() : watchApps.get(at)[1];
                c.drawText(TextUtils.ellipsize(label, new TextPaint(rowLabel), 560 * k, TextUtils.TruncateAt.END).toString(), rowRect.left + 30 * k, base, rowLabel);
                if (!hiddenRow) c.drawText(onOff(on), rowRect.right - 30 * k, base, rowValue);
            }
            float hy = (LIST_TOP + 20 + rows * (LIST_ROW_H + LIST_ROW_GAP) + 36) * k;
            c.drawText(Ui.tr("OK turns an app on or off in Continue Watching."), LIST_X * k + 30 * k, hy, hint);
        }

        // MARK: - Shelf editor

        private void openShelfEditor(boolean top) {
            editingTop = top;
            shelfOrder.clear();
            if (top) {
                shelfOrder.addAll(HomeApps.topButtonKeys());
                rebuildShelfRows(HomeApps.topCandidates(getContext()));
            } else {
                // Only the apps the shelf shows: one that was uninstalled would hold a place (and count toward the
                // limit) without a row to take it off.
                PackageManager pm = getContext().getPackageManager();
                for (String pkg : HomeApps.shelfPackages(getContext())) if (HomeApps.launchIntent(pm, pkg) != null) shelfOrder.add(pkg);
                rebuildShelfRows(HomeApps.shelfCandidates(getContext()));
            }
            pickScroll = 0;
            focus = 0;
            screen = SHELF_EDIT;
        }

        /** Selected apps first, in shelf order, then the rest in the order they came. */
        private void rebuildShelfRows(List<String[]> candidates) {
            shelfRows.clear();
            for (String pkg : shelfOrder) {
                for (String[] cand : candidates) if (cand[0].equals(pkg)) { shelfRows.add(cand); break; }
            }
            for (String[] cand : candidates) if (!shelfOrder.contains(cand[0])) shelfRows.add(cand);
        }

        /** Same rows after a change: keeps the focus on the app that was focused. */
        private void refreshShelfRows(String focusedPkg) {
            List<String[]> all = new ArrayList<>(shelfRows);
            rebuildShelfRows(all);
            for (int i = 0; i < shelfRows.size(); i++) {
                if (!shelfRows.get(i)[0].equals(focusedPkg)) continue;
                int visible = rowCount();
                if (i < pickScroll) pickScroll = i;
                else if (i >= pickScroll + visible) pickScroll = i - visible + 1;
                focus = i - pickScroll;
                break;
            }
            if (editingTop) Prefs.setTopButtons(shelfOrder); else Prefs.setShelf(shelfOrder);
        }

        /** OK: puts the app on the shelf (at the end) or takes it off. */
        private void toggleShelfApp() {
            String pkg = shelfRows.get(pickScroll + focus)[0];
            if (shelfOrder.contains(pkg)) shelfOrder.remove(pkg);
            else if (editingTop || shelfOrder.size() < HomeApps.maxShelf(getContext())) shelfOrder.add(pkg);   // three buttons: no limit to reach
            else return;
            refreshShelfRows(pkg);
        }

        /** ← → : moves a shelf app one place earlier or later. */
        private void moveShelfApp(int dir) {
            String pkg = shelfRows.get(pickScroll + focus)[0];
            int at = shelfOrder.indexOf(pkg), to = at + dir;
            if (at < 0 || to < 0 || to >= shelfOrder.size()) return;
            shelfOrder.remove(at);
            shelfOrder.add(to, pkg);
            refreshShelfRows(pkg);
        }

        private void drawShelfEditor(Canvas c) {
            Paint heading = Ui.text(Ui.displaySemibold, 34 * k, appearance.foreground(0xFFFFFFFF));
            c.drawText(editingTop ? Ui.tr("Top Buttons") : Ui.tr("Shelf"), LIST_X * k + 30 * k, (LIST_TOP - 24) * k, heading);
            int rows = rowCount();
            for (int i = 0; i < rows; i++) {
                String[] app = shelfRows.get(pickScroll + i);
                int place = shelfOrder.indexOf(app[0]);
                float y = (LIST_TOP + 20 + i * (LIST_ROW_H + LIST_ROW_GAP)) * k;
                rowRect.set(LIST_X * k, y, LIST_R * k, y + LIST_ROW_H * k);
                float f = drawRowBackground(c, i);
                boolean off = unavailable(i) != null;
                rowLabel.setColor(off ? blend(appearance.foreground(0x73FFFFFF), 0x731C1C1E, f)
                        : blend(appearance.foreground(place >= 0 ? 0xF2FFFFFF : 0x80FFFFFF),
                                place >= 0 ? INK : 0x801C1C1E, f));
                rowValue.setColor(off ? blend(appearance.foreground(0x59FFFFFF), 0x591C1C1E, f) : blend(appearance.foreground(0xB3FFFFFF), 0xB31C1C1E, f));
                float base = rowRect.centerY() + Ui.halfCap(rowLabel);
                c.drawText(TextUtils.ellipsize(app[1], new TextPaint(rowLabel), 520 * k, TextUtils.TruncateAt.END).toString(), rowRect.left + 30 * k, base, rowLabel);
                float right = rowRect.right - 30 * k;
                if (place >= 0 && !off) {
                    // On the shelf: a check, as in the pickers, after its place.
                    float cw = Symbols.width(getContext(), "check", 26 * k);
                    Symbols.draw(getContext(), c, "check", right - cw / 2, rowRect.centerY(), 26 * k, blend(appearance.foreground(0xFFFFFFFF), INK, f));
                    right -= cw + 16 * k;
                }
                c.drawText(off ? Ui.tr("Unavailable") : place >= 0 ? "#" + (place + 1) : Ui.tr("shelf|Off"), right, base, rowValue);
            }
            Paint hint = Ui.text(Ui.regular, 23 * k, appearance.foreground(0x8CFFFFFF));
            float hy = (LIST_TOP + 20 + rows * (LIST_ROW_H + LIST_ROW_GAP) + 36) * k;
            if (!editingTop && HomeApps.lowRam(getContext())) {
                c.drawText(Ui.tr("This TV has little memory, so the shelf holds fewer apps."), LIST_X * k + 30 * k, hy + 38 * k, hint);
            }
            c.drawText(editingTop ? Ui.tr("OK adds or removes a button. ← → change the order.")
                    : HomeApps.maxShelf(getContext()) == Integer.MAX_VALUE ? Ui.tr("OK adds or removes an app. ← → change the order.")
                    : Ui.trf("OK adds or removes (up to {n}). ← → change the order.", "n", HomeApps.maxShelf(getContext())),
                    LIST_X * k + 30 * k, hy, hint);
        }

        private void openPicker(int which) {
            pickFor = which;
            pickLabels.clear();
            if (which == PICK_CITY) {
                for (String[] city : cities) pickLabels.add(city[0]);
                pickCurrent = -1;
            } else if (which == PICK_LANGUAGE) {
                String[] choices = languageChoices();
                for (String code : choices) {
                    pickLabels.add(code.equals("auto") ? Ui.tr("Automatic") : Ui.languageName(code));
                }
                pickCurrent = java.util.Arrays.asList(choices).indexOf(Prefs.language());
            } else if (which == PICK_COLOR) {
                for (AppearanceColor color : APPEARANCE_COLORS) pickLabels.add(color.label());
                pickCurrent = appearance.ordinal();
            } else if (which <= PICK_SLEEP) {
                pickCurrent = -1;
                for (int i = 0; i < choices.size(); i++) {
                    pickLabels.add(choices.get(i)[1]);
                    if (choices.get(i)[0].equals(choiceNow)) pickCurrent = i;
                }
            } else {
                pickLabels.addAll(appLabels);
                pickCurrent = appPkgs.indexOf(Prefs.keyApp(Prefs.KEYS[which - 1]));
            }
            int visible = Math.min(PICK_VISIBLE, pickLabels.size());
            int at = Math.max(0, pickCurrent);
            pickScroll = Math.max(0, Math.min(at - 3, pickLabels.size() - visible));
            focus = at - pickScroll;
            screen = PICKER;
        }

        /** A long list (the apps): nine rows at a time, the one in use checked. */
        private void drawPicker(Canvas c) {
            Paint heading = Ui.text(Ui.displaySemibold, 34 * k, appearance.foreground(0xFFFFFFFF));
            String title = pickFor == PICK_CITY ? Ui.tr("City")
                    : pickFor == PICK_LANGUAGE ? Ui.tr("Language")
                    : pickFor == PICK_COLOR ? Ui.tr("Accent color")
                    : pickFor == PICK_SLEEP ? Ui.tr("Sleep Timer") : pickFor == PICK_PLACE ? Ui.tr("Position")
                    : keyLabels()[pickFor - 1];
            c.drawText(title, LIST_X * k + 30 * k, (LIST_TOP - 24) * k, heading);
            int rows = rowCount();
            for (int i = 0; i < rows; i++) {
                int at = pickScroll + i;
                float y = (LIST_TOP + 20 + i * (LIST_ROW_H + LIST_ROW_GAP)) * k;
                rowRect.set(LIST_X * k, y, LIST_R * k, y + LIST_ROW_H * k);
                float f = drawRowBackground(c, i);
                boolean off = unavailable(i) != null;
                rowLabel.setColor(off ? blend(appearance.foreground(0x73FFFFFF), 0x731C1C1E, f) : blend(appearance.foreground(0xF2FFFFFF), INK, f));
                float labelX = rowRect.left + 30 * k;
                if (pickFor == PICK_COLOR) {
                    shellPaint.setStyle(Paint.Style.FILL);
                    shellPaint.setColor(APPEARANCE_COLORS[at].lightSurface() ? APPEARANCE_COLORS[at].surface : APPEARANCE_COLORS[at].glass);
                    c.drawCircle(labelX + 12 * k, rowRect.centerY(), 12 * k, shellPaint);
                    if (APPEARANCE_COLORS[at].lightSurface()) {
                        shellPaint.setStyle(Paint.Style.STROKE);
                        shellPaint.setStrokeWidth(1.5f * k);
                        shellPaint.setColor(APPEARANCE_COLORS[at].detail);
                        c.drawCircle(labelX + 12 * k, rowRect.centerY(), 12 * k, shellPaint);
                        shellPaint.setStyle(Paint.Style.FILL);
                    }
                    labelX += 42 * k;
                }
                c.drawText(pickLabels.get(at), labelX, rowRect.centerY() + Ui.halfCap(rowLabel), rowLabel);
                if (off) {
                    rowValue.setColor(blend(appearance.foreground(0x59FFFFFF), 0x591C1C1E, f));
                    c.drawText(Ui.tr("Unavailable"), rowRect.right - 30 * k, rowRect.centerY() + Ui.halfCap(rowLabel), rowValue);
                } else if (at == pickCurrent) {
                    float cw = Symbols.width(getContext(), "check", 26 * k);
                    Symbols.draw(getContext(), c, "check", rowRect.right - 30 * k - cw / 2, rowRect.centerY(), 26 * k, blend(appearance.foreground(0xFFFFFFFF), INK, f));
                }
            }
            Paint hint = Ui.text(Ui.regular, 23 * k, appearance.foreground(0x8CFFFFFF));
            float hy = (LIST_TOP + 20 + rows * (LIST_ROW_H + LIST_ROW_GAP) + 36) * k;
            c.drawText((pickScroll + focus + 1) + " / " + pickLabels.size() + "  ·  " + Ui.tr("OK picks, Back cancels."),
                    LIST_X * k + 30 * k, hy, hint);
        }

        /** "Some" only when one of the services the TV has is off (a service it doesn't have, or a typo in hide_services, doesn't count). */
        private void countServicesOff() {
            someServicesOff = false;
            for (String[] service : Recs.installedServices(getContext())) someServicesOff |= Prefs.serviceOff(service[0]);
        }

        private void toggleService() {
            int at = pickScroll + focus;
            if (at >= services.size()) return;
            String key = services.get(at)[0];
            Prefs.setServiceOff(key, !Prefs.serviceOff(key));
        }

        /** Picks from: one row per streaming service on the TV, On or Off. */
        private void drawServices(Canvas c) {
            Paint heading = Ui.text(Ui.displaySemibold, 34 * k, appearance.foreground(0xFFFFFFFF));
            c.drawText(Ui.tr("Picks from"), LIST_X * k + 30 * k, (LIST_TOP - 24) * k, heading);
            int rows = Math.min(PICK_VISIBLE, services.size());
            for (int i = 0; i < rows; i++) {
                float y = (LIST_TOP + 20 + i * (LIST_ROW_H + LIST_ROW_GAP)) * k;
                rowRect.set(LIST_X * k, y, LIST_R * k, y + LIST_ROW_H * k);
                float f = drawRowBackground(c, i);
                rowLabel.setColor(blend(appearance.foreground(0xF2FFFFFF), INK, f));
                rowValue.setColor(blend(appearance.foreground(0xB3FFFFFF), 0xB31C1C1E, f));
                float base = rowRect.centerY() + Ui.halfCap(rowLabel);
                String[] service = services.get(pickScroll + i);   // the list scrolls past 9 services, like the pickers
                c.drawText(service[1], rowRect.left + 30 * k, base, rowLabel);
                c.drawText(onOff(!Prefs.serviceOff(service[0])), rowRect.right - 30 * k, base, rowValue);
            }
            Paint hint = Ui.text(Ui.regular, 23 * k, appearance.foreground(0x8CFFFFFF));
            float hy = (LIST_TOP + 20 + rows * (LIST_ROW_H + LIST_ROW_GAP) + 36) * k;
            c.drawText(services.isEmpty() ? Ui.tr("No streaming apps on this TV.")
                    : Ui.tr("Titles from a service that is off are left out of the picks."),
                    LIST_X * k + 30 * k, hy, hint);
        }

        private void drawList(Canvas c) {
            boolean keys = screen == REMOTE_KEYS;
            String[] labels = listLabels();
            String[] values = listValues();
            Paint heading = Ui.text(Ui.displaySemibold, 34 * k, appearance.foreground(0xFFFFFFFF));
            c.drawText(keys ? Ui.tr("Remote Buttons") : screen == POWER ? Ui.tr("Sleep Timer") : screen == PICKS ? Ui.tr("Picks") : Ui.tr("Home Settings"),
                    LIST_X * k + 30 * k, (LIST_TOP - 24) * k, heading);
            float pitch = LIST_ROW_H + LIST_ROW_GAP;
            int rows = keys ? labels.length : rowCount(), from = keys ? 0 : pickScroll;
            for (int i = 0; i < rows; i++) {
                float y = (LIST_TOP + 20 + i * pitch) * k;
                rowRect.set(LIST_X * k, y, LIST_R * k, y + LIST_ROW_H * k);
                float f = drawRowBackground(c, i);
                rowLabel.setColor(blend(appearance.foreground(0xF2FFFFFF), INK, f));
                boolean locked = unavailable(i) != null, watchOff = !keys && from + i == WATCH_ROW && watchLocked();
                if (locked) values[from + i] = Ui.tr("Unavailable");
                rowValue.setColor(blend(appearance.foreground(locked ? 0x59FFFFFF : 0xB3FFFFFF), locked ? 0x591C1C1E : 0xB31C1C1E, f));
                if (watchOff) rowValue.setColor(blend(appearance.foreground(0x59FFFFFF), 0x591C1C1E, f));
                if (locked || watchOff) rowLabel.setColor(blend(appearance.foreground(0x73FFFFFF), 0x731C1C1E, f));
                float base = rowRect.centerY() + Ui.halfCap(rowLabel);
                c.drawText(labels[from + i], rowRect.left + 30 * k, base, rowLabel);
                float right = rowRect.right - 30 * k;
                if (!keys && !locked && from + i == WATCH_ROW) {
                    float cw = Symbols.width(getContext(), "chevron_right", 22 * k);
                    Symbols.draw(getContext(), c, "chevron_right", right - cw / 2, rowRect.centerY(), 22 * k,
                            blend(watchOff ? 0x33FFFFFF : 0x66FFFFFF, watchOff ? 0x331C1C1E : 0x991C1C1E, f));
                    right -= cw + 16 * k;
                }
                // A long value (an update that failed, a city) stops short of its label.
                float room = right - rowRect.left - 70 * k - rowLabel.measureText(labels[from + i]);
                c.drawText(TextUtils.ellipsize(values[from + i], rowValueFit, room, TextUtils.TruncateAt.END).toString(),
                        right, base, rowValue);
            }
            Paint hint = Ui.text(Ui.regular, 23 * k, appearance.foreground(0x8CFFFFFF));
            float hy = (LIST_TOP + 20 + rows * pitch + 36) * k;
            // A list longer than the screen says where we are in it, as the app picker does. Photos say where they come
            // from; on the Sleep Timer screen, the timer and Position open a list on OK.
            String where = rows < labels.length ? (from + focus + 1) + " / " + labels.length + "  ·  " : "";
            c.drawText(where + (screen == HOME_SETTINGS && from + focus == PHOTOS_ROW ? (Photos.files(getContext()).isEmpty()
                    ? Ui.tr("Send them from a computer: see “Your own photos” in the README.")
                    : Ui.tr("OK removes them; the arrows turn them on or off."))
                    : screen == POWER && powerRow() != P_SHOW && unavailable(focus) == null ? Ui.tr("OK opens the list. ← → change the value.")
                    : screen == HOME_SETTINGS && from + focus == updatesRow() ? (Updates.ready(updates, installed)
                    ? Ui.tr("OK installs it; Android asks first.") : Ui.tr("OK checks for a new version."))
                    : Ui.tr("OK or the arrows change the value.")), LIST_X * k + 30 * k, hy, hint);
            if (keys) {
                c.drawText(RemoteKeys.VESTEL ? Ui.tr("YouTube, Prime Video and Google Play: the TV itself controls those buttons.")
                        : RemoteKeys.KTC ? Ui.tr("Netflix, YouTube and Prime Video: the TV itself controls those buttons.")
                        : RemoteKeys.SONY ? Ui.tr("Sony default: the button opens what it always did.")
                        : RemoteKeys.FORMOVIE ? Ui.tr("The other buttons: the TV itself controls them.")
                        : RemoteKeys.XIAOMI ? Ui.tr("Xiaomi default: the button opens what it always did.")
                        : RemoteKeys.HISENSE ? Ui.tr("Netflix: the TV itself controls that button.")
                        : RemoteKeys.supported() ? Ui.tr("Disney and Globoplay: the TV itself controls those buttons.")
                        : Ui.tr("TCL remote buttons: on this TV they work as always."), LIST_X * k + 30 * k, hy + 38 * k, hint);
                // No key service on this TV (RemoteKeys.FILTER_SAFE): inside other apps the buttons do nothing.
                if (!RemoteKeys.FILTER_SAFE) c.drawText(Ui.tr("On this TV they work on TV LDZ's home screen only."),
                        LIST_X * k + 30 * k, hy + 76 * k, hint);
            }
        }

        private void activate() {
            Context c = getContext();
            if (tellWhy()) return;
            if (screen == HOME_SETTINGS && settingsCategoriesFocused) {
                if (settingsCategory == QUICK_GUIDE) {
                    new TutorialDialog(activity).show();
                    return;
                }
                settingsCategoriesFocused = false;
                focus = 0;
                pickScroll = 0;
                invalidate();
                spoken.focusMoved();
                return;
            }
            if (screen == HOME_SETTINGS && settingsCategory == OTHER_APPS) {
                CompanionApps.activate(activity, focus);
                invalidate();
                return;
            }
            if (screen == MAIN_INFO) {
                if (focus == 0) {
                    screen = SPEED_TEST;
                    focus = 0;
                    invalidate();
                    spoken.focusMoved();
                    return;
                }
                screen = HOME_SETTINGS;
                focusSettingRow(actionInfoRow());
                invalidate();
                return;
            }
            if (screen == SPEED_TEST) {
                if (focus == 0) startSpeedTest();
                else leaveSpeedTest();
                return;
            }
            else if (screen == THUMB_PICKER) { selectThumbnail(); }
            else if (screen == PHOTO_PICKER) { selectPhoto(); }
            else if (screen == HOME_CHOICE) {
                boolean wantFree = focus != 2;
                boolean fast = focus == 1;
                boolean profileChanged = wantFree && Prefs.fastMode() != fast;
                boolean already = wantFree ? freeActive() : HomeMode.ORIGINAL.equals(state.optString("mode", HomeMode.ORIGINAL));
                if ((!already || profileChanged) && !busy()) {
                    if (wantFree) Prefs.setFastMode(fast);
                    if (!already) HomeMode.request(c, wantFree ? HomeMode.FREE : HomeMode.ORIGINAL);
                    if (wantFree) ModeJob.schedule(c, ModeJob.MEMORY, fast ? "fast" : HomeMode.FREE, 120_000);
                    pendingAt = SystemClock.uptimeMillis();
                }
                screen = HOME_SETTINGS;
                focusSettingRow(actionHomeRow());
            } else if (screen == PICKER && pickFor == PICK_CITY) {
                String[] city = cities.get(pickScroll + focus);
                Prefs.setCity(city[1], city[2], city[3]);
                HomeData.get(c).settingsChanged();
                screen = HOME_SETTINGS;
                focusSettingRow(CITY_ROW);
            } else if (screen == PICKER && pickFor == PICK_COLOR) {
                appearance = APPEARANCE_COLORS[pickScroll + focus];
                Prefs.setAppearanceColor(appearance);
                onSizeChanged(w, h, w, h);
                SleepOverlay.update(c);
                screen = HOME_SETTINGS;
                focusSettingRow(COLOR_ROW);
            } else if (screen == PICKER && pickFor <= PICK_SLEEP) {
                pickPower();
            } else if (screen == PICKER && pickFor == PICK_LANGUAGE) {
                Prefs.setLanguage(languageChoices()[pickScroll + focus]);
                clearSettingLabelCache();
                SleepOverlay.update(c);   // the pill speaks it too
                screen = HOME_SETTINGS;
                focusSettingRow(0);
            } else if (screen == PICKER) {
                int at = pickScroll + focus;
                Prefs.setKeyApp(Prefs.KEYS[pickFor - 1], appPkgs.get(at));
                HomeMode.ensureRemoteService(c, 3_000);
                focus = pickFor - 1;
                screen = REMOTE_KEYS;
            } else if (screen == SHELF_EDIT) {
                toggleShelfApp();
                invalidate();
                return;
            } else if (screen == WATCH_APPS) {
                toggleWatchApp();
                invalidate();
                return;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == actionHomeRow()) {
                if (busy()) return;
                screen = HOME_CHOICE;
                focus = freeActive() ? 0 : 1;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == actionSaverRow()) {
                pause();
                activity.showPreview();
                return;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == actionShelfRow()) {
                openShelfEditor(false);
            } else if (screen == HOME_SETTINGS && homeSettingRow() == actionTopRow()) {
                openShelfEditor(true);
            } else if (screen == HOME_SETTINGS && homeSettingRow() == actionRemoteRow()) {
                HomeMode.ensureRemoteService(c, 0);
                loadApps();
                screen = REMOTE_KEYS;
                focus = 0;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == actionSleepRow()) {
                screen = POWER;
                focus = 0;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == actionTvSettingsRow()) {
                activity.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == actionVolumeRow()) {
                adjust(1);
            } else if (screen == HOME_SETTINGS && homeSettingRow() == actionSoundSettingsRow()) {
                openSoundSettings();
                return;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == actionInfoRow()) {
                screen = MAIN_INFO;
                focus = 0;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == WATCH_ROW) {
                if (watchLocked()) return;
                openWatchApps();
            } else if (screen == HOME_SETTINGS && homeSettingRow() == COLOR_ROW) {
                openPicker(PICK_COLOR);
            } else if (screen == HOME_SETTINGS && Config.CUSTOM_SKIN
                    && (homeSettingRow() == WALLPAPER_ROW || homeSettingRow() == SAVER_BACKGROUND_ROW)) {
                openThumbnailPicker(homeSettingRow() == SAVER_BACKGROUND_ROW);
            } else if (screen == REMOTE_KEYS) {
                openPicker(focus + 1);
            } else if (screen == HOME_SETTINGS && homeSettingRow() == 0) {
                openPicker(PICK_LANGUAGE);
            } else if (screen == HOME_SETTINGS && homeSettingRow() == CITY_ROW) {
                askCity();
                return;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == PHOTOS_ROW) {
                askRemovePhotos();
                return;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == updatesRow()) {
                updateNow();
                return;
            } else if (screen == HOME_SETTINGS && homeSettingRow() == PICKS_ROW) {
                countServicesOff();
                screen = PICKS;
                pickScroll = 0;   // this list is short: it draws from row 0
                focus = 0;
            } else if (screen == PICKS && focus == 1) {
                services.clear();
                services.addAll(Recs.installedServices(c));
                screen = PICK_FROM;
                pickScroll = 0;
                focus = 0;
            } else if (screen == PICK_FROM) {
                toggleService();
                invalidate();
                return;
            } else if (screen == POWER) {
                activatePower();
            } else if (screen == PICKS) {
                adjust(1);
                invalidate();
                return;
            } else if (screen == HOME_SETTINGS) {
                adjust(1);
                invalidate();
                return;
            } else if (focus == 8) {
                screen = MAIN_INFO;
                focus = 0;
            } else if (focus == 0) {
                if (busy()) return;
                screen = HOME_CHOICE;
                focus = freeActive() ? 0 : 1;
            } else if (focus == 1) {
                pause();
                activity.showPreview();
            } else if (focus == 2) {
                screen = HOME_SETTINGS;
                focus = 0;
                pickScroll = 0;
                settingsCategory = 0;
                settingsCategoriesFocused = false;
                watchApps = null;
                scanWatchApps();
            } else if (focus == 3) {
                openShelfEditor(false);
            } else if (focus == 4) {
                openShelfEditor(true);
            } else if (focus == 5) {
                HomeMode.ensureRemoteService(c, 0);   // the buttons work from inside other apps through this service
                loadApps();
                screen = REMOTE_KEYS;
                focus = 0;
            } else if (focus == 6) {
                pickScroll = 0;
                screen = POWER;
                focus = 0;
            } else {
                activity.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            for (Spring s : pop) s.snap(0);
            invalidate();
            spoken.focusMoved();
        }

        private void openSoundSettings() {
            try {
                Intent sound = new Intent("android.settings.SOUND_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (sound.resolveActivity(getContext().getPackageManager()) != null) activity.startActivity(sound);
                else activity.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) {
                Toast.makeText(getContext(), Ui.tr("Couldn't open sound settings"), Toast.LENGTH_SHORT).show();
            }
        }

        private static String[] thumbnailModes(boolean saver) {
            return saver
                    ? new String[] {"sunset", "forest", "snow", "beach", "weather", "selected", "rotate", "photos"}
                    : new String[] {"sunset", "forest", "snow", "beach", "weather", "photos", "rotate"};
        }

        private static String[] thumbnailLabels(boolean saver) {
            return saver
                    ? new String[] {"Sunset landscape", "Green forest mountains", "Snowy mountains", "Beach", "Weather and time", "Use home background", "Rotate landscapes", "Photos"}
                    : new String[] {"Sunset landscape", "Green forest mountains", "Snowy mountains", "Beach", "Weather and time", "Photos", "Rotate landscapes"};
        }

        private String thumbnailCurrent() {
            return thumbnailForSaver ? Prefs.saverBackground() : Prefs.wallpaperMode();
        }

        private String thumbnailLabel(int at) {
            String label = Ui.tr(thumbnailLabels(thumbnailForSaver)[at]);
            return "rotate".equals(thumbnailModes(thumbnailForSaver)[at])
                    ? label + " · " + rotationIntervalLabel(Prefs.wallpaperRotationMinutes()) : label;
        }

        private void loadPersonalWallpaperThumb() {
            clearPersonalWallpaperThumb();
            List<File> files = Photos.files(getContext());
            if (files.isEmpty()) return;
            File photo = files.get(0);
            String selected = Prefs.selectedPhoto();
            for (File file : files) {
                if (file.getName().equals(selected)) { photo = file; break; }
            }
            photoLoader.load(Collections.singletonList(photo), (index, bitmap) -> {
                personalWallpaperThumb = bitmap;
                invalidate();
            });
        }

        private void clearPersonalWallpaperThumb() {
            photoLoader.cancel();
            personalWallpaperThumb = null;
        }

        private void openThumbnailPicker(boolean saver) {
            thumbnailForSaver = saver;
            screen = THUMB_PICKER;
            int current = Math.max(0, java.util.Arrays.asList(thumbnailModes(saver)).indexOf(thumbnailCurrent()));
            thumbnailScroll = Math.max(0, current / PHOTO_COLUMNS - PHOTO_ROWS + 1) * PHOTO_COLUMNS;
            focus = current - thumbnailScroll;
            pickScroll = 0;
            loadWallpaperThumbs();
            loadPersonalWallpaperThumb();
            spoken.focusMoved();
            invalidate();
        }

        private void loadWallpaperThumbs() {
            if (wallpaperThumbs != null) return;
            wallpaperThumbs = new Bitmap[5];
            String[] files = {"wallpapers/sunset.webp", "wallpapers/forest.webp", "wallpapers/snow.webp", "wallpapers/beach.webp",
                    "wallpapers/weather/few_clouds_day.webp"};
            for (int i = 0; i < files.length; i++) {
                try (java.io.InputStream in = getContext().getAssets().open(files[i])) {
                    android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
                    options.inSampleSize = 4;
                    wallpaperThumbs[i] = android.graphics.BitmapFactory.decodeStream(in, null, options);
                } catch (Exception e) { AppLog.w("wallpaper thumbnail: " + e.getMessage()); }
            }
            thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            thumbShade = new Paint(Paint.ANTI_ALIAS_FLAG);
        }

        private void moveThumbnail(int dx, int dy) {
            int count = thumbnailModes(thumbnailForSaver).length;
            int current = thumbnailScroll + focus;
            int next = GridFocus.move(current, count, PHOTO_COLUMNS, dx, dy);
            if (next < thumbnailScroll) thumbnailScroll -= PHOTO_COLUMNS;
            if (next >= thumbnailScroll + photoThumbs.length) thumbnailScroll += PHOTO_COLUMNS;
            focus = next - thumbnailScroll;
        }

        private void moveMainGrid(int dx, int dy) {
            focus = GridFocus.move(focus, rowCount(), 3, dx, dy);
        }

        private void selectThumbnail() {
            String selected = thumbnailModes(thumbnailForSaver)[thumbnailScroll + focus];
            if ("photos".equals(selected)) {
                openPhotoPicker(thumbnailForSaver);
                return;
            }
            if (thumbnailForSaver) Prefs.setSaverBackground(selected);
            else {
                Prefs.setWallpaperMode(selected);
                HomeData.get(getContext()).settingsChanged();
            }
            clearPersonalWallpaperThumb();
            settingsRowCache = null;
            screen = HOME_SETTINGS;
            focusSettingRow(thumbnailForSaver ? SAVER_BACKGROUND_ROW : WALLPAPER_ROW);
            spoken.focusMoved();
        }

        private void drawThumbnailPicker(Canvas c) {
            boolean saver = thumbnailForSaver;
            c.drawText(saver ? Ui.tr("Screensaver background") : Ui.tr("Home screen background"),
                    PHOTO_CARD_X * k, 138 * k, keyHeading);
            String[] modes = thumbnailModes(saver);
            String current = thumbnailCurrent();
            int visible = rowCount();
            TextPaint label = new TextPaint(Ui.text(Ui.medium, 24 * k, appearance.foreground(0xFFF2F6FC)));
            for (int i = 0; i < visible; i++) {
                int at = thumbnailScroll + i;
                String mode = modes[at];
                boolean photos = "photos".equals(mode);
                Bitmap bitmap = at < wallpaperThumbs.length ? wallpaperThumbs[at]
                        : photos ? personalWallpaperThumb : null;
                drawBackgroundCard(c, i, bitmap, photos ? "apps" : "sparkles", thumbnailLabel(at), current.equals(mode), label);
            }
            drawBackgroundPickerFooter(c, thumbnailScroll, visible, modes.length,
                    Ui.tr("Choose with the arrows; OK saves. Back returns."));
        }

        private void openPhotoPicker(boolean saver) {
            photoPickerForSaver = saver;
            photoReturnFocus = focus;
            photoFiles = Photos.files(getContext());
            if (photoFiles.isEmpty()) {
                Toast.makeText(getContext(), Ui.tr("Send photos from Control LDZ first."), Toast.LENGTH_LONG).show();
                Photos.importInbox(getContext(), () -> { photoFiles = Photos.files(getContext()); invalidate(); });
                return;
            }
            screen = PHOTO_PICKER;
            photoScroll = focus = 0;
            loadPhotoThumbnails();
            spoken.focusMoved();
            invalidate();
        }

        private void movePhoto(int dx, int dy) {
            int current = photoScroll + focus;
            int next = GridFocus.move(current, photoFiles.size(), PHOTO_COLUMNS, dx, dy);
            if (next < photoScroll || next >= photoScroll + photoThumbs.length) {
                photoScroll += next < photoScroll ? -PHOTO_COLUMNS : PHOTO_COLUMNS;
                loadPhotoThumbnails();
            }
            focus = next - photoScroll;
        }

        private void loadPhotoThumbnails() {
            clearPhotoThumbnails();
            if (thumbPaint == null) thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            if (thumbShade == null) thumbShade = new Paint(Paint.ANTI_ALIAS_FLAG);
            int end = Math.min(photoFiles.size(), photoScroll + photoThumbs.length);
            List<File> page = new ArrayList<>(photoFiles.subList(photoScroll, end));
            photoLoader.load(page, (index, bitmap) -> {
                photoThumbs[index] = bitmap;
                invalidate();
            });
        }

        private void clearPhotoThumbnails() {
            photoLoader.cancel();
            java.util.Arrays.fill(photoThumbs, null);
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            photoLoader.cancel();
        }

        private void selectPhoto() {
            int at = photoScroll + focus;
            if (at < 0 || at >= photoFiles.size()) return;
            String name = photoFiles.get(at).getName();
            Prefs.setSelectedPhoto(name);
            if (photoPickerForSaver) Prefs.setSaverBackground("photos");
            else {
                Prefs.setWallpaperMode("photos");
                HomeData.get(getContext()).settingsChanged();
            }
            clearPhotoThumbnails();
            clearPersonalWallpaperThumb();
            photoFiles = Collections.emptyList();
            screen = HOME_SETTINGS;
            focusSettingRow(photoPickerForSaver ? SAVER_BACKGROUND_ROW : WALLPAPER_ROW);
            spoken.focusMoved();
        }

        private void drawPhotoPicker(Canvas c) {
            boolean saver = photoPickerForSaver;
            c.drawText(saver ? Ui.tr("Screensaver photos") : Ui.tr("Home background photos"),
                    PHOTO_CARD_X * k, 138 * k, keyHeading);
            TextPaint label = new TextPaint(Ui.text(Ui.medium, 24 * k, appearance.foreground(0xFFF2F6FC)));
            int visible = rowCount();
            String selected = Prefs.selectedPhoto();
            for (int i = 0; i < visible; i++) {
                int at = photoScroll + i;
                drawBackgroundCard(c, i, photoThumbs[i], "apps", Ui.trf("Photo {n}", "n", at + 1),
                        photoFiles.get(at).getName().equals(selected), label);
            }
            drawBackgroundPickerFooter(c, photoScroll, visible, photoFiles.size(),
                    Ui.tr("Choose a photo with the arrows; OK selects it. Back returns."));
        }

        private void drawBackgroundCard(Canvas c, int i, Bitmap bitmap, String symbol, String name,
                                        boolean selected, TextPaint label) {
            RectF card = rowBox(i);
            boolean focused = i == focus;
            thumbShade.setColor(focused ? appearance.tint(0xFF253D57, appearance.glass)
                    : appearance.tint(0xFF15263A, blend(appearance.surface, appearance.glass, 0.26f)));
            c.drawRoundRect(card, 18 * k, 18 * k, thumbShade);
            float inset = PHOTO_INSET * k;
            tmp.set(card.left + inset, card.top + inset, card.right - inset, card.top + inset + PHOTO_IMAGE_H * k);
            if (bitmap != null && !bitmap.isRecycled()) {
                photoClip.rewind();
                photoClip.addRoundRect(tmp, 13.5f * k, 13.5f * k, Path.Direction.CW);
                int saved = c.save();
                c.clipPath(photoClip);
                c.drawBitmap(bitmap, null, tmp, thumbPaint);
                c.restoreToCount(saved);
            } else {
                Symbols.draw(getContext(), c, symbol, card.centerX(), tmp.centerY(), 58 * k,
                        appearance.lightSurface() ? appearance.detail : appearance.tint(0xD9FFFFFF, appearance.focus));
            }
            label.setTextAlign(Paint.Align.CENTER);
            label.setTypeface(focused ? Ui.semibold : Ui.medium);
            c.drawText(TextUtils.ellipsize(name, label, card.width() - 24 * k, TextUtils.TruncateAt.END).toString(),
                    card.centerX(), card.bottom - 18 * k, label);
            if (selected) {
                float badgeX = card.right - 38 * k, badgeY = card.top + 36 * k;
                thumbShade.setColor(appearance.tint(0xFF102438, appearance.lightSurface() ? appearance.focus : appearance.surface));
                c.drawCircle(badgeX, badgeY, 21 * k, thumbShade);
                Symbols.draw(getContext(), c, "check", badgeX, badgeY, 24 * k, 0xFFFFFFFF);
            }
            if (focused) {
                thumbShade.setStyle(Paint.Style.STROKE);
                thumbShade.setStrokeWidth(4.5f * k);
                thumbShade.setColor(appearance.focus);
                c.drawRoundRect(card, 18 * k, 18 * k, thumbShade);
                thumbShade.setStyle(Paint.Style.FILL);
            }
        }

        private void drawBackgroundPickerFooter(Canvas c, int scroll, int visible, int total, String help) {
            Paint footer = hintPaint();
            float left = PHOTO_CARD_X * k, right = (PHOTO_CARD_X + PHOTO_COLUMNS * PHOTO_CARD_W
                    + (PHOTO_COLUMNS - 1) * PHOTO_GAP) * k, baseline = h - 46 * k;
            String range = "";
            if (total > photoThumbs.length) {
                int last = scroll + visible;
                range = Ui.trf("{i} of {n}", "i", (scroll + 1) + "–" + last, "n", total);
                if (scroll > 0) range = "↑ " + range;
                if (last < total) range += " ↓";
                footer.setTextAlign(Paint.Align.RIGHT);
                c.drawText(range, right, baseline, footer);
                footer.setTextAlign(Paint.Align.LEFT);
            }
            c.drawText(TextUtils.ellipsize(help, new TextPaint(footer), right - left - footer.measureText(range) - 22 * k,
                    TextUtils.TruncateAt.END).toString(), left, baseline, footer);
        }

        private Paint hintPaint() { return Ui.text(Ui.regular, 23 * k, appearance.foreground(0x99FFFFFF)); }


    }
}
