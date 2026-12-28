package br.com.ldz.tvldz;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.Looper;
import android.os.IBinder;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.content.ActivityNotFoundException;

/**
 * Sees the remote's keys before any app does, so the app buttons work from inside Netflix, Disney and the rest. The
 * system waits for it on every key (up to half a second), so it runs in a process of its own and does next to nothing.
 */
public class RemoteKeyService extends AccessibilityService {
    private static final long HOME_HOLD_MS = 1000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long homeDownTime = -1, lastShortUp = -1;
    private boolean homeHeld;
    private boolean mainBound, homeBound;
    private final ServiceConnection mainConnection = new KeepConnection();
    private final ServiceConnection homeConnection = new KeepConnection();

    private static final class KeepConnection implements ServiceConnection {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {}
        @Override public void onServiceDisconnected(ComponentName name) {}
    }

    private void bindProcesses() {
        int flags = BIND_AUTO_CREATE | BIND_IMPORTANT;
        if (!mainBound) mainBound = bindService(new Intent(this, RemoteProcessKeepAlive.class), mainConnection, flags);
        if (!homeBound) homeBound = bindService(new Intent(this, RemoteProcessKeepAlive.Home.class), homeConnection, flags);
    }

    private void unbindProcesses() {
        if (mainBound) { unbindService(mainConnection); mainBound = false; }
        if (homeBound) { unbindService(homeConnection); homeBound = false; }
    }
    private final Runnable showRecents = () -> {
        if (homeDownTime < 0 || homeHeld) return;
        homeHeld = true;
        lastShortUp = -1;
        AppLog.w("Home hold: opening recent apps");
        openRecents();
    };
    // Some TV firmware dispatches its own Home action when the key is released.
    private final Runnable confirmRecents = this::openRecents;

    private void openRecents() {
        launch(new Intent(this, RecentsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_HOME) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                    && event.getDownTime() != homeDownTime) {
                // Some TV remotes omit an UP. A new DOWN always starts a fresh gesture.
                handler.removeCallbacks(showRecents);
                handler.removeCallbacks(confirmRecents);
                homeDownTime = event.getDownTime();
                homeHeld = false;
                handler.postAtTime(showRecents, homeDownTime + HOME_HOLD_MS);
            } else if (event.getAction() == KeyEvent.ACTION_UP) {
                handler.removeCallbacks(showRecents);
                // A busy main thread can deliver UP before the scheduled callback runs.
                if (homeDownTime >= 0 && !homeHeld && !event.isCanceled()
                        && event.getEventTime() - homeDownTime >= HOME_HOLD_MS) {
                    showRecents.run();
                }
                if (homeHeld && !event.isCanceled()) {
                    handler.removeCallbacks(confirmRecents);
                    handler.postDelayed(confirmRecents, 150);
                }
                if (homeDownTime >= 0 && !homeHeld && !event.isCanceled()) {
                    long now = event.getEventTime();
                    long gap = lastShortUp < 0 ? Long.MAX_VALUE : now - lastShortUp;
                    if (gap >= 200 && gap <= 750) {
                        lastShortUp = -1;
                        ModeJob.schedule(this, ModeJob.CLEAN_MEMORY, "", 0);
                    } else if (gap >= 200) {
                        lastShortUp = now;
                    }
                    launch(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                            .setClass(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            .putExtra(HomeActivity.EXTRA_HOME_HANDLED, true));
                }
                homeDownTime = -1;
                homeHeld = false;
            }
            return true;
        }
        return RemoteKeys.onKey(this, event);
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        // TCL AppClean force-stops the whole package if any process becomes cached (importance 400).
        if (RemoteKeys.TCL && android.os.Build.VERSION.SDK_INT == 28) bindProcesses();
        handler.removeCallbacks(showRecents);
        handler.removeCallbacks(confirmRecents);
        homeDownTime = lastShortUp = -1;
        homeHeld = false;
        AppLog.w("Remote key service connected at " + SystemClock.uptimeMillis());
    }

    private void launch(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            AppLog.w("Home gesture could not open activity: " + e.getClass().getSimpleName());
        }
    }

    @Override public boolean onUnbind(Intent intent) {
        unbindProcesses();
        handler.removeCallbacks(showRecents);
        handler.removeCallbacks(confirmRecents);
        homeDownTime = lastShortUp = -1;
        homeHeld = false;
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        unbindProcesses();
        handler.removeCallbacks(showRecents);
        handler.removeCallbacks(confirmRecents);
        super.onDestroy();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override public void onInterrupt() {}
}
