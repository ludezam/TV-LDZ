package br.com.ldz.tvldz;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.FrameMetrics;
import android.view.Window;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.TextView;

import java.util.ArrayDeque;

/**
 * The TV LDZ home screen (Android's "Home" role in TV LDZ mode). It runs in the :home process: if it crashes,
 * the safety net in the main process keeps working. On the 3rd crash within 5 min, the Watchdog gives the home screen
 * back to the TV's original one.
 */
public class HomeActivity extends Activity {
    /** Opens All Apps (a remote's All Apps button, RemoteKeys). */
    static final String EXTRA_ALL_APPS = "br.com.ldz.tvldz.ALL_APPS";
    static final String EXTRA_HOME_HANDLED = "br.com.ldz.tvldz.HOME_HANDLED";
    private HomeView home;
    private long lastHomePress;
    private static HomeActivity active;
    private int prefsVersion = Prefs.version;   // settings changed while we were away: start over
    private final Object frameLock = new Object();
    private final ArrayDeque<Long> frameSamples = new ArrayDeque<>();
    private long frameBudgetNanos = 16_666_667L;
    private final long activityCreatedAt = SystemClock.elapsedRealtime();
    private volatile long firstFrameMs = -1;
    private final Window.OnFrameMetricsAvailableListener frameListener = (window, metrics, dropCount) -> {
        if (firstFrameMs < 0) firstFrameMs = SystemClock.elapsedRealtime() - activityCreatedAt;
        long duration = metrics.getMetric(FrameMetrics.TOTAL_DURATION);
        if (duration <= 0) return;
        synchronized (frameLock) {
            if (frameSamples.size() == 600) frameSamples.removeFirst();
            frameSamples.addLast(duration);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isHomeIntent(getIntent())) lastHomePress = SystemClock.elapsedRealtime();
        active = this;
        Watchdog.install(this);
        SleepTimer.listen(this);
        SleepTimer.check(this);
        if (Watchdog.crashedTooOften(this)) {
            // Don't try to draw again: only show a notice while the main process restores the original home screen.
            HomeMode.requestRevertHome(this);
            TextView t = new TextView(this);
            t.setText(Ui.tr("TV LDZ's home screen ran into a problem.\nGoing back to the TV's original home screen…"));
            t.setTextColor(Color.WHITE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            t.setGravity(Gravity.CENTER);
            t.setBackgroundColor(Color.rgb(7, 11, 30));
            setContentView(t);
            return;
        }
        Ui.init(this);
        home = new HomeView(this);
        setContentView(home);
        getWindow().setBackgroundDrawable(null);
        if (getIntent().getBooleanExtra(EXTRA_ALL_APPS, false)) home.showAllApps();
    }

    @Override protected void onResume() {
        super.onResume();
        // Some TCL Android 9 firmware force-stops our package when another app opens.
        // Restore the remote filter when the launcher comes back to the foreground.
        if (RemoteKeys.TCL && Build.VERSION.SDK_INT == 28 && Capabilities.adb(this)) {
            HomeMode.ensureRemoteService(this, 3_000);
        }
        // TCL's Android 11 records the home activity as translucent (occludesParent=false) whatever its theme says:
        // Android then keeps the app just left visible, and home tasks are layered under all others, so that app stays
        // on screen over ours. Opaque again on every resume (setTranslucent is public from Android 11).
        if (RemoteKeys.TCL && Build.VERSION.SDK_INT >= 30) setTranslucent(false);
        if (Build.VERSION.SDK_INT >= 24) {
            float refresh = getWindowManager().getDefaultDisplay().getRefreshRate();
            if (refresh > 0) frameBudgetNanos = Math.round(1_000_000_000.0 / refresh * 1.5);
            getWindow().addOnFrameMetricsAvailableListener(frameListener, new Handler(Looper.getMainLooper()));
        }
        if (prefsVersion != Prefs.version) {
            prefsVersion = Prefs.version;
            HomeData.get(this).settingsChanged();
            recreate();   // a new language or city: draw everything again
            return;
        }
        if (home != null) home.resume();
        Updates.tellOnce(this);   // an update the week's check got ready: said once
    }

    @Override protected void onPause() {
        if (Build.VERSION.SDK_INT >= 24) getWindow().removeOnFrameMetricsAvailableListener(frameListener);
        long[] samples;
        synchronized (frameLock) {
            samples = new long[frameSamples.size()];
            int i = 0;
            for (Long sample : frameSamples) samples[i++] = sample;
            frameSamples.clear();
        }
        HomeMode.recordFrameMetrics(this, Prefs.fastMode() ? "fast" : HomeMode.FREE, samples, frameBudgetNanos, firstFrameMs);
        if (home != null) home.pause();
        super.onPause();
    }

    /** Home button pressed on the home screen: back to the entry state (focus on the first app, sheet closed). */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (home == null) return;
        if (intent.getBooleanExtra(EXTRA_HOME_HANDLED, false)) {
            lastHomePress = 0;
        } else if (isHomeIntent(intent)) {
            long now = SystemClock.elapsedRealtime();
            long elapsed = now - lastHomePress;
            // Ignore duplicate deliveries and require two distinct Home launches.
            if (lastHomePress != 0 && elapsed < 200) return;
            if (lastHomePress != 0 && elapsed <= 750) {
                lastHomePress = 0;
                ModeJob.schedule(this, ModeJob.CLEAN_MEMORY, "", 0);
            } else lastHomePress = now;
        } else lastHomePress = 0;
        if (intent.getBooleanExtra(EXTRA_ALL_APPS, false)) home.showAllApps();
        else home.reset(true);
    }

    private static boolean isHomeIntent(Intent intent) {
        return intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_HOME) && !intent.getBooleanExtra(EXTRA_ALL_APPS, false);
    }

    /** The remote provider shares :home so settings changes can redraw the active TV screen immediately. */
    static void remoteSettingsChanged() {
        HomeActivity current = active;
        if (current == null) return;
        current.runOnUiThread(() -> { if (current.home != null) current.home.remoteSettingsChanged(); });
    }

    @Override protected void onDestroy() {
        if (active == this) active = null;
        if (home != null) home.destroy();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        // Home is a destination, not an app task to dismiss back to the previous player.
        if (home != null) home.reset(!Prefs.fastMode());
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (RemoteKeys.onKey(this, event)) return true;
        if (home != null && home.onKey(event)) return true;
        return super.dispatchKeyEvent(event);
    }

}
