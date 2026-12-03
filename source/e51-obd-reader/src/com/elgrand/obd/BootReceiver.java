package com.elgrand.obd;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts the trip recorder when the head unit boots (or the app is updated). */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        TripService.note("Start signal: " + i.getAction());
        TripService.start(c, "boot");
    }
}
