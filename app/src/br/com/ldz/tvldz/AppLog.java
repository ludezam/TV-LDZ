package br.com.ldz.tvldz;

import android.util.Log;

/** The app's log (adb logcat -s TVLDZ). Never logs keys. */
final class AppLog {
    private AppLog() {}

    static void w(String message) {
        Log.i("TVLDZ", message);
    }
}
