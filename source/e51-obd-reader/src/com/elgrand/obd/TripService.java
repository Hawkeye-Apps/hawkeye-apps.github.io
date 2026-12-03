package com.elgrand.obd;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * Trip recorder: starts with the head unit, runs in the background on GPS, and adds engine figures whenever
 * the app is connected to the dongle. Never touches Wi-Fi.
 */
public class TripService extends Service {
    static volatile Trips trips;                      // shared with the screen (main thread)
    private static final List<String> early = new ArrayList<>();
    private static final int NOTE_ID = 51;

    private final Handler h = new Handler(Looper.getMainLooper());
    private LocationManager lm;
    private boolean gpsOn;
    private volatile float gpsKmh = Float.NaN;
    private volatile long gpsMono;
    private Location prev;
    private long lastNote, lastGpsTry;
    private String noteText = "";
    private BroadcastReceiver screenRx;
    private SharedPreferences prefs;

    // ------------------------------------------------------------------ starting / stopping

    static void start(Context c, String why) {
        SharedPreferences p = c.getSharedPreferences("obd", MODE_PRIVATE);
        if (!p.getBoolean("trip_auto", true)) { note("Trip recorder is off in Settings (" + why + ")"); return; }
        try {
            Intent i = new Intent(c, TripService.class).putExtra("why", why);
            c.startForegroundService(i);
        } catch (Exception e) { note("Couldn't start the trip recorder: " + e); }
    }

    static void stop(Context c) {
        Trips t = trips;
        if (t != null) { t.event("Trip recorder switched off"); t.save(System.currentTimeMillis()); }
        c.stopService(new Intent(c, TripService.class));
    }

    /** Log a line even before the recorder exists. */
    static void note(String s) {
        Trips t = trips;
        if (t != null) t.event(s);
        else synchronized (early) { early.add(s); }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("obd", MODE_PRIVATE);
        Units.metric = prefs.getBoolean("units_kmh", false);
        startForeground(NOTE_ID, notification("Trip recorder starting…"));
        if (trips == null) {
            final SharedPreferences tp = getSharedPreferences("trips", MODE_PRIVATE);
            trips = new Trips(new Trips.Store() {
                @Override public String get(String k) { return tp.getString(k, null); }
                @Override public void put(String k, String v) { tp.edit().putString(k, v).apply(); }
            }, System.currentTimeMillis());
        }
        synchronized (early) { for (String s : early) trips.event(s); early.clear(); }
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        startGps();
        screenRx = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String a = i.getAction();
                Trips t = trips;
                if (t == null || a == null) return;
                if (Intent.ACTION_SCREEN_OFF.equals(a)) t.sleeping(System.currentTimeMillis());
                else if (Intent.ACTION_SHUTDOWN.equals(a)) { t.event("Shutting down"); t.save(System.currentTimeMillis()); }
                else t.event(a.substring(a.lastIndexOf('.') + 1));
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF); f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SHUTDOWN); f.addAction(Intent.ACTION_POWER_CONNECTED); f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(screenRx, f);
        h.post(tick);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String why = i == null ? "restarted by Android" : i.getStringExtra("why");
        trips.event("Trip recorder running (" + (why == null ? "?" : why) + ")" + (gpsOn ? " · GPS on" : " · no GPS"));
        return START_STICKY;
    }

    @Override public void onDestroy() {
        h.removeCallbacks(tick);
        if (lm != null && gpsOn) try { lm.removeUpdates(gps); } catch (Exception ignored) { }
        if (screenRx != null) try { unregisterReceiver(screenRx); } catch (Exception ignored) { }
        Trips t = trips;
        if (t != null) t.save(System.currentTimeMillis());
        super.onDestroy();
    }

    @Override public void onTaskRemoved(Intent root) {
        MainActivity.killedFromRecents();          // puts Wi-Fi back if a session was running; the recorder carries on
    }

    // ------------------------------------------------------------------ GPS

    private void startGps() {
        lastGpsTry = SystemClock.elapsedRealtime();
        if (gpsOn || lm == null) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            trips.event("No Location permission yet · GPS not used (open the app once and allow Location)");
            return;
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, gps, Looper.getMainLooper());
            gpsOn = true;
        } catch (Exception e) { trips.event("GPS not available: " + e.getMessage()); }
    }

    private final LocationListener gps = new LocationListener() {
        @Override public void onLocationChanged(Location l) {
            if (l.hasAccuracy() && l.getAccuracy() > 30) return;          // poor fix: ignore
            Theme.place(TripService.this, l.getLatitude(), l.getLongitude());   // day / night only
            float kmh;
            if (l.hasSpeed()) kmh = l.getSpeed() * 3.6f;
            else if (prev != null && l.getTime() > prev.getTime()) kmh = l.distanceTo(prev) / ((l.getTime() - prev.getTime()) / 1000f) * 3.6f;
            else { prev = l; return; }
            prev = l;
            if (kmh < 0 || kmh > 250) return;
            gpsKmh = kmh; gpsMono = SystemClock.elapsedRealtime();
            TripFeed.gpsKmh = kmh; TripFeed.tGps = System.currentTimeMillis();
        }
        @Override public void onStatusChanged(String p, int s, Bundle b) { }
        @Override public void onProviderEnabled(String p) { note("GPS switched on"); }
        @Override public void onProviderDisabled(String p) { note("GPS switched off"); }
    };

    // ------------------------------------------------------------------ the tick

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long mono = SystemClock.elapsedRealtime(), wall = System.currentTimeMillis();
            Trips t = trips;
            if (t != null) {
                float g = mono - gpsMono < 3500 ? gpsKmh : Float.NaN;
                try { t.tick(wall, mono, g); } catch (Exception e) { t.event("Trip error: " + e); }
                if (!gpsOn && mono - lastGpsTry > 60_000) startGps();
                if (mono - lastNote > 30_000) { lastNote = mono; updateNote(t); }
            }
            h.postDelayed(this, 1000);
        }
    };

    private void updateNote(Trips t) {
        Trips.B b = t.b[Trips.THIS];
        String s = t.tripOpen ? "Trip · " + Trips.fmt1(Units.dist(b.dist)) + " " + Units.distUnit() + " · " + Trips.hm(b.drive) + " driving" + (TripFeed.connected ? " · engine data" : "")
                : "Trip recorder · waiting to move" + (gpsOn ? "" : " · no GPS");
        if (s.equals(noteText)) return;
        noteText = s;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTE_ID, notification(s));
    }

    private Notification notification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel("trip") == null) {
            NotificationChannel ch = new NotificationChannel("trip", "Trip recorder", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), 0);
        return new Notification.Builder(this, "trip")
                .setSmallIcon(getApplicationInfo().icon)
                .setContentTitle("E51 OBD")
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(open)
                .build();
    }
}
