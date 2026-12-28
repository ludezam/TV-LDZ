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
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A remote-friendly view of the TV's recent tasks. Shell access is already used by memory cleanup. */
public class RecentsActivity extends Activity {
    private static final int MAX_RECENT_APPS = 5;
    // Accessed on the main thread. Show the last result while ADB refreshes it.
    private static ArrayList<Task> cachedTasks = new ArrayList<>();
    private static final Pattern HEADER = Pattern.compile("(?m)^\\s*\\* Recent #\\d+: (?:Task|TaskRecord)\\{[^\\n]*?#(\\d+)[^\\n]*");
    private static final Pattern COMPONENT = Pattern.compile("(?:realActivity=|cmp=)([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)/([a-zA-Z0-9_.$]+)");
    static final class Task {
        final int id;
        final String pkg, component;
        Task(int id, String pkg, String cls) { this.id = id; this.pkg = pkg; component = pkg + "/" + cls; }
    }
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
        status.setTextColor(0xffffffff);
        status.setGravity(Gravity.CENTER);
        root.addView(status, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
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
                ArrayList<Task> tasks = parse(adb.shell("dumpsys activity recents"));
                runOnUiThread(() -> {
                    loading = false;
                    if (isFinishing() || isDestroyed() || generation != loadGeneration) return;
                    cachedTasks = tasks;
                    status.setText(Ui.tr("No recent apps."));
                    status.setVisibility(tasks.isEmpty() ? View.VISIBLE : View.GONE);
                    if (!carousel.hasTasks(tasks)) carousel.setTasks(tasks);
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    loading = false;
                    if (!isFinishing() && !isDestroyed() && generation == loadGeneration && cachedTasks.isEmpty())
                        status.setText(Ui.tr("Recent apps need TV debugging to be available."));
                });
            }
        }, "recent-tasks").start();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // The firmware may deliver Home again just after release.
        if (SystemClock.uptimeMillis() - lastLoadAt > 750) load();
    }

    static ArrayList<Task> parse(String dump) {
        ArrayList<Task> tasks = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Matcher headers = HEADER.matcher(dump);
        ArrayList<Integer> starts = new ArrayList<>(), ends = new ArrayList<>(), ids = new ArrayList<>();
        while (headers.find()) {
            starts.add(headers.start());
            ends.add(headers.end());
            try { ids.add(Integer.parseInt(headers.group(1))); } catch (NumberFormatException e) { ids.add(-1); }
        }
        for (int i = 0; i < starts.size() && tasks.size() < MAX_RECENT_APPS; i++) {
            String block = dump.substring(starts.get(i), i + 1 < starts.size() ? starts.get(i + 1) : dump.length());
            String header = dump.substring(starts.get(i), ends.get(i));
            if (header.contains("type=home") || header.contains("type=recents") || header.contains("type=assistant")
                    || block.contains("activityType=2 ") || block.contains("activityType=3 ")
                    || block.contains("activityType=4 ") || block.contains("isAvailable=false")) continue;
            Matcher component = COMPONENT.matcher(block);
            if (!component.find()) continue;
            String pkg = component.group(1);
            if (pkg.equals(HomeMode.PKG) || ids.get(i) < 0 || !seen.add(pkg)) continue;
            tasks.add(new Task(ids.get(i), pkg, component.group(2)));
        }
        return tasks;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) carousel.move(-1);
                else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) carousel.move(1);
                else if (event.getRepeatCount() == 0) carousel.openSelected();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void focusTask(Task task) {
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
