package br.com.ldz.tvldz;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;

/** Bound by the active remote accessibility service to keep the app's other processes non-cached. */
public class RemoteProcessKeepAlive extends Service {
    private final IBinder binder = new Binder();

    @Override public IBinder onBind(Intent intent) { return binder; }

    /** The launcher runs in :home. */
    public static class Home extends RemoteProcessKeepAlive {}
}
