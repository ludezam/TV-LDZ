package br.com.ldz.tvldz;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** Stops running, launchable apps through the TV's already authorized ADB connection. */
final class MemoryCleanup {
    private MemoryCleanup() {}

    static void run(Context c) {
        PackageManager pm = c.getPackageManager();
        Set<String> homes = packages(pm, Intent.CATEGORY_HOME);
        Set<String> apps = packages(pm, Intent.CATEGORY_LAUNCHER);
        apps.addAll(packages(pm, Intent.CATEGORY_LEANBACK_LAUNCHER));
        apps.removeAll(homes);
        StringBuilder command = new StringBuilder();
        for (String pkg : apps) {
            if (!pkg.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+")
                    || HomeMode.protectedFromCleanup(pkg)) continue;
            try {
                ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
                // Keep TV firmware components running. Known streaming apps can also be preinstalled.
                if ((info.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                        && !HomeApps.knownStreamingApp(pkg)) continue;
            } catch (PackageManager.NameNotFoundException e) {
                continue;
            }
            command.append("if pidof ").append(pkg).append(" >/dev/null 2>&1; then am force-stop --user 0 ")
                    .append(pkg).append(" && echo LDZ_STOPPED; fi; ");
        }
        try (Adb adb = Adb.connect(c, 3000, null)) {
            String result = command.length() == 0 ? "" : adb.shell(command.toString());
            if (result.contains("Error") || result.contains("Exception")) throw new IOException("force-stop failed");
            notifyUser(c, result.contains("LDZ_STOPPED") ? Ui.tr("Memory cleanup completed.") : Ui.tr("No running apps to close."));
        } catch (IOException | RuntimeException e) {
            AppLog.w("Memory cleanup failed: " + e.getMessage());
            notifyUser(c, Ui.tr("Memory cleanup needs TV debugging to be available."));
        }
    }

    private static Set<String> packages(PackageManager pm, String category) {
        Set<String> out = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
            if (r.activityInfo != null) out.add(r.activityInfo.packageName);
        }
        return out;
    }

    private static void notifyUser(Context c, String message) {
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(c, message, Toast.LENGTH_SHORT).show());
    }
}
