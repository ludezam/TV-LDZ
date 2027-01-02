package br.com.ldz.tvldz;

import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.content.Intent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;

/** A remote-friendly view of the TV's recent tasks. Shell access is already used by memory cleanup. */
public class RecentsActivity extends Activity {
    // Keep the last successful list while Android refreshes it.
    private static ArrayList<RecentTasks.Task> cachedTasks = new ArrayList<>();
    private RecentCarousel carousel;
    private TextView status;
    private boolean opening;
    private int loadGeneration;
    private long lastLoadAt;
    private boolean loading;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.init(this);
        FrameLayout root = new FrameLayout(this);
        carousel = new RecentCarousel(this, this::focusTask);
        root.addView(carousel, new FrameLayout.LayoutParams(-1, -1));
        status = new TextView(this);
        status.setText(Ui.tr("Loading recent apps…"));
        status.setTextSize(20);
        status.setTextColor(Prefs.appearanceColor().foreground(0xffffffff));
        status.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams notice = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        notice.bottomMargin = Math.round(22 * getResources().getDisplayMetrics().density);
        root.addView(status, notice);
        setContentView(root);
        if (!cachedTasks.isEmpty()) {
            carousel.setTasks(cachedTasks);
            status.setVisibility(View.GONE);
        }
        load();
    }

    private void load() {
        if (loading) return;
        loading = true;
        lastLoadAt = SystemClock.uptimeMillis();
        final int generation = ++loadGeneration;
        new Thread(() -> {
            try (Adb adb = Adb.connect(getApplicationContext(), 3000, null)) {
                ArrayList<RecentTasks.Task> tasks = RecentTasks.parse(adb.shell("dumpsys activity recents"), getPackageName());
                runOnUiThread(() -> {
                    loading = false;
                    if (isFinishing() || isDestroyed() || generation != loadGeneration) return;
                    if (tasks == null) {
                        showStatus(cachedTasks.isEmpty() ? Ui.tr("This TV could not list recent apps.")
                                : Ui.tr("Showing the last available recent apps."));
                        return;
                    }
                    cachedTasks = tasks;
                    status.setText(Ui.tr("No recent apps."));
                    status.setVisibility(tasks.isEmpty() ? View.VISIBLE : View.GONE);
                    if (!carousel.hasTasks(tasks)) carousel.setTasks(tasks);
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    loading = false;
                    if (!isFinishing() && !isDestroyed() && generation == loadGeneration) {
                        showStatus(cachedTasks.isEmpty() ? Ui.tr("Recent apps need TV debugging to be available.")
                                : Ui.tr("Showing the last available recent apps."));
                    }
                });
            }
        }, "recent-tasks").start();
    }

    private void showStatus(String message) {
        status.setText(message);
        status.setVisibility(View.VISIBLE);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // The firmware may deliver Home again just after release.
        if (SystemClock.uptimeMillis() - lastLoadAt > 750) load();
    }

    @Override protected void onResume() {
        super.onResume();
        carousel.refreshAppearance();
        status.setTextColor(Prefs.appearanceColor().foreground(0xffffffff));
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) carousel.move(-1);
                else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) carousel.move(1);
                else if (event.getRepeatCount() == 0) carousel.openFromRemote();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void focusTask(RecentTasks.Task task) {
        if (opening) return;
        opening = true;
        new Thread(() -> {
            boolean ok = false;
            try (Adb adb = Adb.connect(getApplicationContext(), 3000, null)) {
                // Task focus can report success on Android TV even for a detached task. Resolve the
                // exported launcher entry so Android can bring its existing task forward.
                String start = "am start --user 0 -a android.intent.action.MAIN -f 0x10200000";
                String result = adb.shell(start + " -c android.intent.category.LEANBACK_LAUNCHER -p " + task.pkg);
                ok = started(result);
                if (!ok) {
                    result = adb.shell(start + " -c android.intent.category.LAUNCHER -p " + task.pkg);
                    ok = started(result);
                }
                if (!ok) {
                    result = adb.shell(start + " -n '" + task.component + "'");
                    ok = started(result);
                }
            } catch (IOException | RuntimeException ignored) {}
            final boolean success = ok;
            runOnUiThread(() -> {
                opening = false;
                if (success) finish();
                else Toast.makeText(this, Ui.tr("Couldn't reopen this app."), Toast.LENGTH_SHORT).show();
            });
        }, "focus-task").start();
    }

    private static boolean started(String result) {
        return result.contains("Starting: Intent") && !result.contains("Error")
                && !result.contains("Exception") && !result.contains("Permission Denial");
    }

}
