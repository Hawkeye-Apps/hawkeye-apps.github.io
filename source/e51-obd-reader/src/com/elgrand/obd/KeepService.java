package com.elgrand.obd;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Runs only while connected, so swiping the app away still puts the Wi-Fi back. */
public class KeepService extends Service {
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int f, int id) { return START_NOT_STICKY; }
    @Override public void onTaskRemoved(Intent root) {
        MainActivity.killedFromRecents();
        stopSelf();
    }
}
