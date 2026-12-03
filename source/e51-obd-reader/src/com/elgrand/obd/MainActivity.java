package com.elgrand.obd;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StrictMode;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements ObdView.Host {

    static final String VERSION = "1.16";
    private static MainActivity live;

    private ObdView view;
    private SharedPreferences prefs;
    private final ObdLog log = new ObdLog();
    private WifiSwitch wifi;
    private ObdSession session, lastSession;
    private Thread sessionThread;
    private boolean running, pickThenStart, wantStartAfterPermission, wantPickAfterPermission;
    private String ssid, pass, host;
    private int port, switchMode;
    private boolean askedStorage;

    // pick list (parallel to the pop-up items)
    private final List<String> pickSsid = new ArrayList<>();
    private final List<Boolean> pickSecured = new ArrayList<>();
    private BroadcastReceiver scanRx;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        live = this;
        StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());   // allow file:// share on the fallback path
        Theme.init(this);
        prefs = getSharedPreferences("obd", 0);
        ssid = prefs.getString("ssid", "");
        pass = prefs.getString("pass", "");
        host = prefs.getString("host", "192.168.0.10");
        port = prefs.getInt("port", 35000);
        switchMode = prefs.contains("wifi_switch") ? prefs.getInt("wifi_switch", WifiSwitch.ON)
                : prefs.getInt("switch", 0) == 3 ? WifiSwitch.OFF : WifiSwitch.ON;     // from v0.8's AUTO / POP-UP / SILENT / OFF
        wifi = new WifiSwitch(this, log);
        useBt = prefs.getBoolean("link_bt", false);
        BleLink.ctx = getApplicationContext();
        btMac = prefs.getString("bt_mac", ""); btName = prefs.getString("bt_name", "");
        catchCrashes();
        Units.metric = prefs.getBoolean("units_kmh", false);
        TripService.start(this, "app opened");
        cleanUpLeftover();
        pruneRecordings();
        view = new ObdView(this, this);
        view.tripTab = Math.max(0, Math.min(Trips.N - 1, prefs.getInt("trip_tab", 0)));
        setContentView(view);
        immersive();
        view.setPage(ObdView.P_CONN);          // cold start opens on CONNECTION (START is there); from the background it stays put
        if (!ssid.isEmpty()) view.barText = "Not connected · Tap the red light";
        loadSlots();
        refreshInfo();
        view.postDelayed(snowWatch, 2000);
    }

    private void immersive() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) immersive(); }

    // ---- blue light: is the dongle's Wi-Fi in the scan list? (Wi-Fi mode, not connected; checked every 15 s while open)
    private final Runnable seenWatch = new Runnable() { @Override public void run() { checkSeen(true); view.postDelayed(this, 15000); } };
    private final android.content.BroadcastReceiver scanDone = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) { checkSeen(false); }
    };

    @SuppressWarnings("deprecation")
    private void checkSeen(boolean scan) {
        if (running) return;
        if (useBt || ssid.isEmpty()) { if (view.seen != 0 || !view.seenText.isEmpty()) { view.seen = 0; view.seenText = ""; view.invalidate(); } return; }
        android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (wm == null) return;
        if (scan) { try { wm.startScan(); } catch (Exception ignored) { } }     // Android may throttle this; the last results still count
        boolean found = ssid.equals(wifi.currentSsid());
        int lvl = Integer.MIN_VALUE, n = 0;
        try {
            List<android.net.wifi.ScanResult> l = wm.getScanResults();
            long now = android.os.SystemClock.elapsedRealtime() * 1000;
            if (l != null) for (android.net.wifi.ScanResult r : l) {
                n++;
                if (ssid.equals(r.SSID) && now - r.timestamp < 90_000_000L) { found = true; lvl = Math.max(lvl, r.level); }
            }
        } catch (Exception ignored) { }
        String t = found ? ssid + " seen" + (lvl == Integer.MIN_VALUE ? "" : " · " + (lvl > -65 ? "good" : lvl > -78 ? "fair" : "weak") + " signal")
                : n == 0 ? "No Wi-Fi list · is location on?" : ssid + " not seen · switched off?";
        int s = found ? 1 : 0;
        if (s != view.seen || !t.equals(view.seenText)) {
            boolean changed = s != view.seen || view.seenText.isEmpty();
            view.seen = s; view.seenText = t;
            if (changed) bar(found ? "Dongle seen · Tap the blue light to connect" : "Dongle not seen · Switched off? Button under the dash");
            view.invalidate();
        }
    }

    @Override protected void onResume() { super.onResume(); inFront = true;
        try { registerReceiver(scanDone, new android.content.IntentFilter(android.net.wifi.WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)); } catch (Exception ignored) { }
        view.removeCallbacks(seenWatch); view.post(seenWatch); Theme.night = Theme.computeNight(); view.refreshClock(); }
    @Override protected void onPause() {
        inFront = false;
        view.removeCallbacks(seenWatch);
        try { unregisterReceiver(scanDone); } catch (Exception ignored) { }
        super.onPause();
    }

    // ---- SNOW 雪道: opens when the car's Snow switch goes on (while connected), back to the last page when it goes off
    private boolean inFront, snowWas, snowPopped;
    private final Runnable snowWatch = new Runnable() {
        @Override public void run() {
            boolean on = Snow.switchOn(System.currentTimeMillis());
            if (on != snowWas) {
                snowWas = on; view.snowSwitch = on;
                if (on) log.add("Snow switch on");
                if (on && prefs.getBoolean("snow_auto", true)) {
                    if (view.popup != ObdView.POP_NONE) view.closePopup();
                    view.setPage(ObdView.P_SNOW);
                    if (!inFront) {          // in the background: bring the app up over whatever is showing
                        snowPopped = true;
                        try { startActivity(new Intent(MainActivity.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); }
                        catch (Exception e) { snowPopped = false; }
                    }
                } else if (!on && view.page == ObdView.P_SNOW && !view.demo) {
                    view.setPage(view.snowReturn);
                    if (snowPopped && inFront) moveTaskToBack(true);   // it popped up over another app: go back to it
                    snowPopped = false;
                }
                view.invalidate();
            }
            view.postDelayed(this, 600);
        }
    };

    /** If the app was killed while on the dongle (silent mode), remove the network it added last time. */
    @SuppressWarnings("deprecation")
    /** If the app ever crashes: put Wi-Fi back, write the error into the log and save it to Download. */
    private void catchCrashes() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try {
                    java.io.StringWriter sw = new java.io.StringWriter();
                    e.printStackTrace(new java.io.PrintWriter(sw));
                    log.section("CRASH in thread " + t.getName() + " (v" + VERSION + ")");
                    log.raw(sw.toString());
                    if (running) { try { if (session != null) session.stop(); } catch (Throwable ignored) { } try { wifi.release(); } catch (Throwable ignored) { } }
                    if (rec != null) { rec.close(); saveCsv(); }
                    if (stamp.isEmpty()) stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.UK).format(new Date());
                    saveLog(true);
                } catch (Throwable ignored) { }
                if (prev != null) prev.uncaughtException(t, e); else System.exit(2);
            }
        });
    }

    /** The app keeps its own copy of each CSV while recording; keep the newest 10 (Download keeps every one). */
    private void pruneRecordings() {
        try {
            File[] fs = new File(getExternalFilesDir(null), "rec").listFiles();
            if (fs == null || fs.length <= 10) return;
            java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
                @Override public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); }
            });
            for (int i = 10; i < fs.length; i++) fs[i].delete();
        } catch (Exception ignored) { }
    }

    private void cleanUpLeftover() {
        int id = prefs.getInt("added_id", -1);
        if (id >= 0) {
            try {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                wm.disableNetwork(id); wm.removeNetwork(id); wm.reconnect();
            } catch (Exception ignored) { }
            prefs.edit().putInt("added_id", -1).apply();
        }
    }

    // ================================================================ START / STOP


    private boolean needPermissions() {
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT <= 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED && !askedStorage) { askedStorage = true; need.add(Manifest.permission.WRITE_EXTERNAL_STORAGE); }
        if (need.isEmpty()) return false;
        requestPermissions(need.toArray(new String[0]), 1);
        return true;
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            toast("Location permission is needed to see Wi-Fi names");
        }
        boolean loc = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (!loc) { wantPickAfterPermission = false; wantStartAfterPermission = false;
            bar("Allow Location (Settings › Apps › E51 OBD › Permissions) so Wi-Fi names can be read"); return; }
        if (wantPickAfterPermission) { wantPickAfterPermission = false; openPicker(pickThenStart); }
        else if (wantStartAfterPermission) { wantStartAfterPermission = false; begin(); }
    }

    private void locationCheck() {
        try {
            LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 28 && !lm.isLocationEnabled()) {
                toast("Turn Location on so Android shows Wi-Fi names");
                startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            }
        } catch (Exception ignored) { }
    }

    private boolean autoDash;

    private void begin() {
        if (running) return;
        autoDash = false;
        if (useBt && btMac.isEmpty()) { showBtPick(true); return; }
        if (!useBt && ssid.isEmpty() && switchMode != WifiSwitch.OFF) { openPicker(true); return; }
        if (checking) { toast("BT CHECK is still running"); return; }
        if (needPermissions()) { wantStartAfterPermission = true; return; }
        running = true;
        view.running = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        startService(new Intent(this, KeepService.class));
        log.clear();
        saved.clear();
        pendingSave = false;
        stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.UK).format(new Date());
        log.section("E51 OBD READER v" + VERSION);
        log.add("Started " + new Date());
        log.add("Phone / head unit: " + Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + "), Android " + Build.VERSION.RELEASE + " API " + Build.VERSION.SDK_INT);
        runBt = useBt;
        if (runBt) log.add("Settings: Bluetooth dongle " + btName + " (" + btMac + ")");
        else log.add("Settings: dongle Wi-Fi \"" + ssid + "\", address " + host + ":" + port + ", switch " + WifiSwitch.NAMES[switchMode]);
        log.section(runBt ? "BLUETOOTH" : "WI-FI");
        for (int i = 0; i < 4; i++) { view.stepState[i] = ObdSession.S_PENDING; view.stepText[i] = ""; }
        view.table = new Param[0]; view.tableName = "";
        view.backTo = "";
        if (runBt) {                        // Bluetooth: Wi-Fi is left alone (the hotspot stays on)
            step(ObdSession.STEP_WIFI, ObdSession.S_OK, "Bluetooth · " + btName + " · Wi-Fi unchanged");
            bar("Linking to " + btName + " by Bluetooth…");
            ObdSession s = new ObdSession(null, new ArrayList<String>(), new ArrayList<Integer>(), listener, log);
            s.btMac = btMac;
            launch(s);
            view.invalidate();
            return;
        }
        step(ObdSession.STEP_WIFI, ObdSession.S_WORKING, switchMode == WifiSwitch.OFF ? "Using current Wi-Fi" : "Joining " + ssid + "…");
        join();          // v1.6: straight to the Wi-Fi switch, as in v0.1–v0.7 (the scan check / wait loop is gone)
        view.invalidate();
    }

    private void join() {
        view.backTo = "";
        bar("Switching Wi-Fi…");
        step(ObdSession.STEP_WIFI, ObdSession.S_WORKING, switchMode == WifiSwitch.OFF ? "Using current Wi-Fi" : "Joining " + ssid + "…");
        wifi.connect(ssid, pass, switchMode, new WifiSwitch.Cb() {
            @Override public void onConnected(Network net, String how) { if (running) connected(net, how); }
            @Override public void onFailed(String why) {
                if (!running) return;
                log.add("Wi-Fi failed: " + why);
                if (why.startsWith("Couldn't join")) why = "Couldn't join " + ssid + " · is the dongle powered? Tap the red light to retry";
                step(ObdSession.STEP_WIFI, ObdSession.S_FAIL, why);
                finishRun("Wi-Fi: " + why);
            }
            @Override public void onStatus(String s) { step(ObdSession.STEP_WIFI, ObdSession.S_WORKING, s); }
        });
        view.backTo = wifi.previousSsid.equals(ssid) ? "" : wifi.previousSsid;
        if (switchMode == WifiSwitch.OFF) view.backTo = "";
    }

    @SuppressWarnings("deprecation")
    private void connected(Network net, String how) {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        try { cm.bindProcessToNetwork(net); } catch (Exception e) { log.add("bindProcessToNetwork failed: " + e); }
        String now = wifi.currentSsid();
        String gw = wifi.gateway(net);
        log.add("On the dongle network via " + how + ": " + wifi.currentDetails() + ", gateway " + gw);
        prefs.edit().putInt("added_id", wifi.addedId()).apply();     // so a crash or kill doesn't leave it behind
        step(ObdSession.STEP_WIFI, ObdSession.S_OK, (now.isEmpty() ? ssid : now) + (gw.isEmpty() ? "" : " · gw " + gw));
        List<String> hosts = new ArrayList<>(Arrays.asList(host, gw, "192.168.0.10", "192.168.4.1"));
        List<Integer> ports = new ArrayList<>(Arrays.asList(port, 35000, 23));
        log.add("Will try " + hosts + " on ports " + ports);
        launch(new ObdSession(net.getSocketFactory(), hosts, ports, listener, log));
    }

    private void launch(ObdSession s) {
        session = s;
        startRecorder();
        session.recorder = rec;
        session.store = new ObdSession.ProbeStore() {
            @Override public String load(String ecu) { return prefs.getString("probe_" + ecu, null); }
            @Override public void save(String ecu, String data) { prefs.edit().putString("probe_" + ecu, data).apply(); }
        };
        view.econ = session.econ;
        view.switches = session.switches;
        view.switchBytes = session.switchBytes;
        lastSession = session;
        applyFocus();
        sessionThread = new Thread(session, "obd");
        sessionThread.start();
    }

    private final ObdSession.Listener listener = new ObdSession.Listener() {
        @Override public void onStep(final int s, final int st, final String t) { runOnUiThread(new Runnable() { @Override public void run() { step(s, st, t); } }); }
        @Override public void onTable(final Param[] t, final String which) { runOnUiThread(new Runnable() { @Override public void run() { view.table = t; view.tableName = which; view.invalidate(); } }); }
        @Override public void onProgress(final String b) { runOnUiThread(new Runnable() { @Override public void run() {
            bar(b); refreshInfo();
            if (b.startsWith("Live") && !autoDash) {      // connected: after 5 s on CONNECTION, go to DASH 1 by itself
                autoDash = true;
                view.postDelayed(new Runnable() { @Override public void run() { if (running && view.page == ObdView.P_CONN) view.setPage(ObdView.P_DASH); } }, 5000);
            }
        } }); }
        private volatile boolean queued;
        private final Runnable redraw = new Runnable() { @Override public void run() { queued = false; view.invalidate(); } };
        @Override public void onUpdate() {
            // at most ~6 redraws a second on the PX5, and the latest reading is always drawn
            if (!queued) { queued = true; view.postDelayed(redraw, 160); }
        }
        @Override public void onEnded(final String why) { runOnUiThread(new Runnable() { @Override public void run() { finishRun(why); } }); }
        @Override public void onJob(final String text, final int state) { runOnUiThread(new Runnable() { @Override public void run() {
            view.iavlSub = text;
            if (state != 0) { iavlBusy = false; toast(text); if (rec != null) rec.mark(state == 1 ? "IAVL_DONE" : "IAVL_FAILED"); refreshInfo(); }
            view.invalidate();
        } }); }
    };

    private void stopTapped() {
        if (!running) return;
        bar("Stopping…");
        if (session != null) session.stop();
        else finishRun("Stopped");
    }

    private void finishRun(String why) {
        if (!running) return;
        running = false;
        view.running = false;
        session = null;
        String back = runBt ? "" : wifi.release();
        prefs.edit().putInt("added_id", -1).apply();
        log.add("Ended: " + why);
        stopService(new Intent(this, KeepService.class));
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (rec != null) { rec.close(); log.add("Recorded " + rec.rows + " readings to " + csvName()); saveCsv(); rec = null; }
        saveLog(false);                                   // now, in case the app is closed
        pendingSave = true;                               // and again once Wi-Fi is back (the log notes where it went)
        view.postDelayed(new Runnable() { @Override public void run() { if (pendingSave) saveLog(true); } }, 9500);
        view.postDelayed(new Runnable() { @Override public void run() { if (pendingSave) { pendingSave = false; saveLog(true); } } }, 32000);
        acStage = 0; iavlBusy = false;
        view.iavlSub = "IAVL · tap to run"; view.acSub = "Watch idle with A/C load"; view.markSub = "Note a rough moment in the log";
        bar(why + " · log saved to Download");
        if (!back.isEmpty()) toast("Wi-Fi going back to " + back);
        view.postDelayed(new Runnable() { @Override public void run() { checkSeen(true); } }, 4000);
        view.invalidate();
    }

    // ================================================================ LOG + CSV

    private String stamp = "";
    private CsvRecorder rec;
    private boolean pendingSave;
    private final java.util.HashMap<String, Uri> saved = new java.util.HashMap<>();

    private String logName() { return "E51-OBD-log-" + stamp + ".txt"; }
    private String csvName() { return "E51-OBD-data-" + stamp + ".csv"; }

    private void startRecorder() {
        if (!prefs.getBoolean("record", true)) return;
        try {
            File dir = new File(getExternalFilesDir(null), "rec");
            rec = new CsvRecorder(dir, csvName(), "E51 OBD Reader v" + VERSION + " · " + Build.MODEL + " · started " + new Date());
            log.add("RECORD on: " + rec.file.getAbsolutePath());
        } catch (Exception e) { rec = null; log.add("RECORD failed to start: " + e); }
    }

    /** LOG: save the log (and the CSV so far) to Download and offer them to Drive / email etc. */
    void onLog() {
        if (log.text().isEmpty()) { toast("Nothing logged yet · tap the light to connect first"); return; }
        if (running && session != null) log.add("LOG pressed while running");
        ArrayList<Uri> uris = new ArrayList<>();
        Uri l = saveLog(true);
        if (l != null) uris.add(l);
        if (rec != null) rec.flush();
        Uri c = saveCsv();
        if (c != null) uris.add(c);
        if (uris.isEmpty()) return;
        Intent i = new Intent(uris.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
        i.setType(uris.size() > 1 ? "text/*" : "text/plain");
        if (uris.size() > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        else i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        i.putExtra(Intent.EXTRA_SUBJECT, "E51 OBD log " + stamp);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(Intent.createChooser(i, "Send to Drive, email…")); } catch (Exception e) { toast("Saved in Download"); }
    }

    private Uri saveLog(boolean quiet) {
        try {
            Trips t = TripService.trips;
            String txt = log.text() + (t == null ? "" : "\n==== TRIP RECORDER (recent events) ====\n" + t.eventLog());
            Uri u = save(logName(), "text/plain", txt.getBytes("UTF-8"));
            if (u != null && !quiet) toast("Log saved: Download/" + logName());
            return u;
        } catch (Exception e) { return null; }
    }

    private Uri saveCsv() {
        File f = new File(new File(getExternalFilesDir(null), "rec"), csvName());
        if (stamp.isEmpty() || !f.exists()) return null;
        try { return save(csvName(), "text/csv", null, f); }
        catch (Exception e) { log.add("CSV copy failed: " + e); return null; }
    }

    /** Download folder via MediaStore (Android 10+, overwriting this run's file), else the public Download folder. */
    private Uri save(String name, String mime, byte[] data) { return save(name, mime, data, null); }

    /** Writes data, or copies the file src in 32 KB pieces (long recordings never sit in memory). */
    private static void put(OutputStream o, byte[] data, File src) throws java.io.IOException {
        try {
            if (src == null) { o.write(data); return; }
            java.io.FileInputStream in = new java.io.FileInputStream(src);
            try { byte[] b = new byte[32 * 1024]; int k; while ((k = in.read(b)) > 0) o.write(b, 0, k); }
            finally { in.close(); }
        } finally { o.close(); }
    }

    private Uri save(String name, String mime, byte[] data, File src) {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentResolver cr = getContentResolver();
                Uri uri = saved.get(name);
                if (uri == null) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                }
                if (uri != null) {
                    put(cr.openOutputStream(uri, "wt"), data, src);
                    saved.put(name, uri);
                    return uri;
                }
            } catch (Exception e) { log.add("MediaStore save failed: " + e); saved.remove(name); }
        }
        File[] dirs = {Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), getExternalFilesDir(null)};
        for (File d : dirs) {
            try {
                if (d == null) continue;
                d.mkdirs();
                File f = new File(d, name);
                put(new FileOutputStream(f), data, src);
                return Uri.fromFile(f);
            } catch (Exception e) { log.add("Save to " + d + " failed: " + e); }
        }
        toast("Couldn't save " + name);
        return null;
    }

    // ================================================================ dongle picker

    private void openPicker(boolean thenStart) {
        pickThenStart = thenStart;
        if (needPermissions()) { wantPickAfterPermission = true; return; }
        locationCheck();
        final WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (!wm.isWifiEnabled()) { try { wm.setWifiEnabled(true); } catch (Exception ignored) { } }
        if (scanRx == null) {
            scanRx = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { if (view.popup == ObdView.POP_PICK) showPick(false); } };
            registerReceiver(scanRx, new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION));
        }
        boolean started = false;
        try { started = wm.startScan(); } catch (Exception ignored) { }
        showPick(started);
    }

    private static boolean looksLikeDongle(String s) {
        String l = s.toLowerCase(Locale.UK);
        return l.contains("obd") || l.contains("elm") || l.contains("v-link") || l.contains("vlink") || l.contains("vgate")
                || l.contains("clk") || l.contains("konnwei") || l.contains("icar") || l.contains("wifi_obd") || l.contains("veepeak") || l.contains("car");
    }

    private void showPick(boolean scanning) {
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        List<ScanResult> res;
        try { res = wm.getScanResults(); } catch (Exception e) { res = new ArrayList<>(); }
        final String current = wifi.currentSsid();
        LinkedHashMap<String, ScanResult> best = new LinkedHashMap<>();
        for (ScanResult r : res) {
            if (r.SSID == null || r.SSID.isEmpty()) continue;
            ScanResult o = best.get(r.SSID);
            if (o == null || r.level > o.level) best.put(r.SSID, r);
        }
        List<ScanResult> list = new ArrayList<>(best.values());
        Collections.sort(list, new Comparator<ScanResult>() {
            int rank(ScanResult r) { return r.SSID.equals(ssid) ? 0 : looksLikeDongle(r.SSID) ? 1 : r.SSID.equals(current) ? 2 : 3; }
            @Override public int compare(ScanResult a, ScanResult b) { int d = rank(a) - rank(b); return d != 0 ? d : b.level - a.level; }
        });
        List<ObdView.Item> items = new ArrayList<>();
        pickSsid.clear(); pickSecured.clear();
        if (!ssid.isEmpty() && !best.containsKey(ssid)) {      // remembered but not heard right now
            items.add(new ObdView.Item(ssid, "Not heard right now · tap to use anyway", "LAST USED", true));
            pickSsid.add(ssid); pickSecured.add(!pass.isEmpty());
        }
        for (ScanResult r : list) {
            boolean sec = r.capabilities != null && (r.capabilities.contains("WPA") || r.capabilities.contains("WEP") || r.capabilities.contains("SAE"));
            String sig = r.level > -60 ? "Strong" : r.level > -75 ? "Good" : "Weak";
            String sub = sig + " · " + (sec ? "password" : "open");
            if (r.SSID.equals(current)) sub += " · connected now";
            else if (looksLikeDongle(r.SSID)) sub += " · looks like an OBD dongle";
            if (r.frequency > 4900) sub += " · 5 GHz";
            boolean mine = r.SSID.equals(ssid);
            items.add(new ObdView.Item(r.SSID, sub, mine ? "LAST USED" : "", mine));
            pickSsid.add(r.SSID); pickSecured.add(sec);
        }
        items.add(new ObdView.Item("TYPE NAME…", "Dongle not listed? Enter its Wi-Fi name and password", "", false));
        pickSsid.add(null); pickSecured.add(false);
        String foot = scanning ? "Scanning…" : (list.isEmpty() ? "No Wi-Fi heard · Location on? · tap outside, then try again" : "Remembered · change it here in Settings only");
        view.showPopup(ObdView.POP_PICK, "DONGLE Wi-Fi", "接続", items, foot);
    }

    void onPick(int i) {
        if (i < 0 || i >= pickSsid.size()) return;
        String s = pickSsid.get(i);
        if (s == null) { askName(); return; }
        if (pickSecured.get(i) && !(s.equals(ssid) && !pass.isEmpty())) { askPassword(s); return; }
        choose(s, pickSecured.get(i) && s.equals(ssid) ? pass : "");
    }

    private void choose(String s, String p) {
        ssid = s; pass = p;
        prefs.edit().putString("ssid", ssid).putString("pass", pass).apply();
        view.closePopup();
        bar("Not connected · Tap the red light");
        if (pickThenStart) begin();
    }

    private AlertDialog.Builder dialog(String title) {
        return new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title);
    }

    private EditText field(String hint, String value, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setText(value); e.setSingleLine(true);
        e.setInputType(password ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_CLASS_TEXT);
        return e;
    }

    private LinearLayout box(View... vs) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        l.setPadding(pad, pad / 2, pad, 0);
        for (View v : vs) l.addView(v);
        return l;
    }

    private void askName() {
        final EditText n = field("Wi-Fi name (SSID)", ssid, false), p = field("Password (empty if open)", pass, true);
        dialog("Dongle Wi-Fi").setView(box(n, p))
                .setPositiveButton("OK", new android.content.DialogInterface.OnClickListener() { @Override public void onClick(android.content.DialogInterface d, int w) { String s = n.getText().toString().trim(); if (!s.isEmpty()) choose(s, p.getText().toString()); } })
                .setNegativeButton("Cancel", null).show();
    }

    private void askPassword(final String s) {
        final EditText p = field("Password", s.equals(ssid) ? pass : "", true);
        dialog(s + " · password").setView(box(p))
                .setPositiveButton("OK", new android.content.DialogInterface.OnClickListener() { @Override public void onClick(android.content.DialogInterface d, int w) { choose(s, p.getText().toString()); } })
                .setNegativeButton("Cancel", null).show();
    }

    // ================================================================ settings

    private static final String[] SWITCH_SUB = {
            "Moves to the dongle when you connect, back when you stop · no pop-ups",
            "Uses whatever Wi-Fi is connected; doesn't switch"};
    private static final String[] DN_NAMES = {"Sunset / sunrise", "Set times", "Always day", "Always night"};

    void onSetting(int i) {
        if (view.popup == ObdView.POP_SETTINGS && i < 3) {
            if (i == 0) { useBt = !useBt; prefs.edit().putBoolean("link_bt", useBt).apply(); }
            else if (i == 1) { showBtPick(false); return; }
            else { runBtCheck(); return; }
            showSettings();
            return;
        }
        i -= 3;
        if (view.popup == ObdView.POP_SETTINGS) {
            switch (i) {
                case 0: openPicker(false); return;
                case 1: askAddress(); return;
                case 2: switchMode = 1 - switchMode; prefs.edit().putInt("wifi_switch", switchMode).apply(); break;
                case 3: prefs.edit().putBoolean("record", !prefs.getBoolean("record", true)).apply(); break;
                case 4: {
                    int n = 0;
                    SharedPreferences.Editor ed = prefs.edit();
                    for (String k : prefs.getAll().keySet()) if (k.startsWith("probe_")) { ed.remove(k); n++; }
                    ed.apply();
                    toast(n > 0 ? "The full reading check will run at the next connect" : "Nothing saved yet");
                    break;
                }
                case 5: showDisplay(); return;
                case 6: {
                    boolean on = !prefs.getBoolean("trip_auto", true);
                    prefs.edit().putBoolean("trip_auto", on).commit();
                    if (on) TripService.start(this, "switched on in Settings"); else TripService.stop(this);
                    break;
                }
                case 7: Units.metric = !Units.metric; prefs.edit().putBoolean("units_kmh", Units.metric).apply(); break;
                case 8: {
                    Trips t = TripService.trips;
                    if (t != null) { t.resetSpeed(); toast("Speed correction reset · learning again from GPS"); }
                    else toast("Turn the trip recorder on first: it learns the correction from GPS");
                    break;
                }
                case 9: view.closePopup(); view.setPage(ObdView.P_SNOW); return;
                case 10: {
                    boolean on = !prefs.getBoolean("snow_auto", true);
                    prefs.edit().putBoolean("snow_auto", on).apply();
                    if (on && needsOverlay()) {
                        toast("Allow \"display over other apps\" so SNOW can pop up from the background");
                        try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) { }
                    }
                    break;
                }
                default: break;
            }
        }
        showSettings();
    }

    private void showSettings() {
        List<ObdView.Item> it = new ArrayList<>();
        it.add(new ObdView.Item("DONGLE TYPE", useBt ? "Bluetooth · Wi-Fi is left alone" : "Wi-Fi · the PX5 switches to the dongle's network", useBt ? "BLUETOOTH" : "Wi-Fi", false));
        it.add(new ObdView.Item("BT DONGLE", btMac.isEmpty() ? "None picked · pair it in the PX5's Bluetooth first" : btName + " · " + btMac, "PICK", false));
        it.add(new ObdView.Item("BT CHECK", "Tests the PX5 and the dongle · saved in the log", "RUN", false));
        it.add(new ObdView.Item("DONGLE Wi-Fi", ssid.isEmpty() ? "Not chosen yet · tap to choose" : ssid + (pass.isEmpty() ? " · open" : " · password saved"), "", false));
        it.add(new ObdView.Item("ADDRESS", host + " : " + port + " · the network's gateway is tried too", "", false));
        it.add(new ObdView.Item("Wi-Fi SWITCH", SWITCH_SUB[switchMode], WifiSwitch.NAMES[switchMode], false));
        boolean recOn = prefs.getBoolean("record", true);
        it.add(new ObdView.Item("RECORD DATA", recOn ? "Every reading to a CSV in Download, for analysis" : "Off · only the text log is saved", recOn ? "ON" : "OFF", false));
        it.add(new ObdView.Item("RE-CHECK READINGS", "Run the full 25 s reading check again at the next connect", "", false));
        it.add(new ObdView.Item("DISPLAY", DN_NAMES[Theme.dnMode], "", false));
        boolean tripOn = prefs.getBoolean("trip_auto", true);
        it.add(new ObdView.Item("TRIP RECORDER", tripOn ? "Starts with the head unit · GPS, plus engine data while connected" : "Off · trips not recorded", tripOn ? "ON" : "OFF", false));
        it.add(new ObdView.Item("UNITS", Units.metric ? "km/h, km and km/L (as the car's own display)" : "mph, miles and UK mpg", Units.metric ? "KM/H" : "MPH", false));
        it.add(new ObdView.Item("SPEED FIX", "Car speed × " + Param.num(TripFeed.speedFactor, 2) + " · learnt from GPS · tap to reset", "RESET", false));
        it.add(new ObdView.Item("SNOW SCREEN", "Open 雪道 now · DEMO shows each colour", "OPEN", false));
        boolean snowOn = prefs.getBoolean("snow_auto", true);
        it.add(new ObdView.Item("SNOW POP-UP", !snowOn ? "Off · open it from SNOW SCREEN instead"
                : needsOverlay() ? "On · needs \"display over other apps\" · tap to allow" : "Opens by itself when the Snow switch is pressed (while connected)", snowOn ? "ON" : "OFF", false));
        view.showPopup(ObdView.POP_SETTINGS, "SETTINGS", "設定", it, running ? "Changes apply at the next connect" : "E51 OBD Reader v" + VERSION + " · test build");
    }

    // ================================================================ BLUETOOTH DONGLE

    private boolean useBt, runBt;
    private String btMac = "", btName = "";
    private final List<android.bluetooth.BluetoothDevice> btList = new ArrayList<>();
    private boolean btThenStart, checking;

    private void showBtPick(boolean thenStart) {
        btThenStart = thenStart;
        android.bluetooth.BluetoothAdapter a = BtLink.adapter();
        if (a == null) { toast("Android can't see a Bluetooth chip on this unit · run BT CHECK"); return; }
        if (!a.isEnabled()) { try { a.enable(); } catch (Throwable ignored) { } toast("Turning Bluetooth on · try again in a moment"); return; }
        btList.clear();
        List<ObdView.Item> it = new ArrayList<>();
        try { btList.addAll(a.getBondedDevices()); } catch (Throwable ignored) { }
        for (android.bluetooth.BluetoothDevice d : btList) {
            boolean phone = BtLink.isPhone(d);
            it.add(new ObdView.Item(BtLink.name(d), d.getAddress() + " · " + BtLink.type(d) + (phone ? " · phone" : ""), d.getAddress().equals(btMac) ? "✓" : "", d.getAddress().equals(btMac)));
        }
        it.add(new ObdView.Item("BLUETOOTH SETTINGS", "Pair the dongle here first · PIN is usually 1234 or 0000", "OPEN", false));
        view.showPopup(ObdView.POP_BT, "BT DONGLE", "接続", it, "Paired devices");
    }

    private void onBtPick(int i) {
        if (i >= btList.size()) {
            view.closePopup();
            try { startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); } catch (Exception e) { toast("Open the PX5's Bluetooth app and pair the dongle"); }
            return;
        }
        android.bluetooth.BluetoothDevice d = btList.get(i);
        btMac = d.getAddress(); btName = BtLink.name(d);
        prefs.edit().putString("bt_mac", btMac).putString("bt_name", btName).apply();
        view.closePopup();
        toast("Bluetooth dongle: " + btName);
        if (btThenStart) begin(); else showSettings();
    }

    /** BT CHECK: can Android see the PX5's Bluetooth, does the phone stay on, does the dongle link and wake the ECU. */
    private void runBtCheck() {
        if (running) { toast("Stop the connection first (tap the green light)"); return; }
        if (checking) return;
        checking = true;
        log.clear();
        stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.UK).format(new Date());
        log.section("BT CHECK · E51 OBD READER v" + VERSION);
        log.add("Started " + new Date() + " on " + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE + " API " + Build.VERSION.SDK_INT);
        final List<ObdView.Item> rows = new ArrayList<>();
        rows.add(new ObdView.Item("…  CHECKING", "Takes up to a minute with the dongle", "", false));
        view.showPopup(ObdView.POP_BTCHECK, "BT CHECK", "確認", rows, "Saved to the log in Download");
        new Thread(new Runnable() { @Override public void run() {
            try { btCheck(rows); } catch (Throwable e) { log.add("BT CHECK error: " + e); btRow(rows, false, "CHECK STOPPED", String.valueOf(e), ""); }
            runOnUiThread(new Runnable() { @Override public void run() { checking = false; saveLog(true); } });
        } }, "btcheck").start();
    }

    private void btRow(final List<ObdView.Item> rows, boolean ok, String label, String sub, String right) {
        log.add((ok ? "OK   " : "FAIL ") + label + " · " + sub);
        final ObdView.Item item = new ObdView.Item((ok ? "✓  " : "✗  ") + label, sub, right, false);
        runOnUiThread(new Runnable() { @Override public void run() {
            if (!rows.isEmpty() && rows.get(rows.size() - 1).label.startsWith("…")) rows.remove(rows.size() - 1);
            rows.add(item);
            if (checking) rows.add(new ObdView.Item("…  CHECKING", "", "", false));
            if (view.popup == ObdView.POP_BTCHECK) view.showPopup(ObdView.POP_BTCHECK, "BT CHECK", "確認", rows, "Saved to the log in Download");
        } });
    }

    private void btCheck(List<ObdView.Item> rows) throws InterruptedException {
        android.bluetooth.BluetoothAdapter a = BtLink.adapter();
        if (a == null) {
            btRow(rows, false, "PX5 BLUETOOTH", "Android can't see a Bluetooth chip: the PX5's Bluetooth is a separate module", "");
            btRow(rows, false, "RESULT", "Apps can't reach Bluetooth here · use the ESP32 route", "NO");
            return;
        }
        if (!a.isEnabled()) {
            log.add("Bluetooth is off; turning it on");
            try { a.enable(); } catch (Throwable ignored) { }
            for (int i = 0; i < 20 && !a.isEnabled(); i++) Thread.sleep(250);
        }
        java.util.Set<android.bluetooth.BluetoothDevice> bonded = null;
        try { bonded = a.getBondedDevices(); } catch (Throwable e) { log.add("getBondedDevices: " + e); }
        int n = bonded == null ? 0 : bonded.size();
        String an = ""; try { an = a.getName(); } catch (Throwable ignored) { }
        log.add("Adapter \"" + an + "\" " + (a.isEnabled() ? "on" : "OFF") + ", " + n + " paired:");
        android.bluetooth.BluetoothDevice phone = null;
        if (bonded != null) for (android.bluetooth.BluetoothDevice d : bonded) {
            Boolean c = BtLink.connected(d);
            log.add("  " + BtLink.name(d) + " · " + d.getAddress() + " · " + BtLink.type(d) + (BtLink.isPhone(d) ? " · PHONE" : "") + " · connected: " + (c == null ? "?" : c));
            if (BtLink.isPhone(d) && (phone == null || Boolean.TRUE.equals(c))) phone = d;
        }
        btRow(rows, a.isEnabled(), "PX5 BLUETOOTH", "Android sees it · " + (a.isEnabled() ? "on" : "off") + (an.isEmpty() ? "" : " · \"" + an + "\"") + " · " + n + " paired", "");
        Boolean phoneBefore = phone == null ? null : BtLink.connected(phone);
        if (btMac.isEmpty()) {
            btRow(rows, false, "DONGLE", "None picked · pair it in the PX5's Bluetooth, then Settings › BT DONGLE", "");
            return;
        }
        android.bluetooth.BluetoothDevice d = a.getRemoteDevice(btMac);
        String type = BtLink.type(d);
        final String[] dongleStep = {""};
        ObdSession s = new ObdSession(null, new ArrayList<String>(), new ArrayList<Integer>(), new ObdSession.Listener() {
            @Override public void onStep(int step, int state, String text) { if (step == ObdSession.STEP_DONGLE) dongleStep[0] = text; }
            @Override public void onTable(Param[] t, String w) { }
            @Override public void onProgress(String b) { }
            @Override public void onUpdate() { }
            @Override public void onEnded(String why) { }
            @Override public void onJob(String t, int st) { }
        }, log);
        s.btMac = btMac; s.checkOnly = true;
        long t0 = System.currentTimeMillis();
        s.run();
        boolean linked = s.address.startsWith("Bluetooth");
        if (!linked) {
            btRow(rows, false, "DONGLE LINK", btName + " · " + type + " · " + dongleStep[0], "");
            btRow(rows, false, "RESULT", "Ignition on? If the PX5's Bluetooth shows it connected, disconnect it there (keep it paired) and run again", "NO");
            return;
        }
        btRow(rows, true, "DONGLE LINK", btName + " · " + s.linkHow, "");
        if (phone != null) {
            Boolean after = BtLink.connected(phone);
            if (Boolean.TRUE.equals(phoneBefore) && Boolean.FALSE.equals(after)) btRow(rows, false, "PHONE", BtLink.name(phone) + " dropped when the dongle joined: one at a time", "");
            else if (Boolean.TRUE.equals(after)) btRow(rows, true, "PHONE", BtLink.name(phone) + " still connected alongside the dongle", "");
            else btRow(rows, true, "PHONE", BtLink.name(phone) + " wasn't connected to Android's Bluetooth (calls may use the PX5's own module)", "");
        } else btRow(rows, true, "PHONE", "No phone paired in Android's Bluetooth (calls may use the PX5's own module)", "");
        String id = s.dongleId.isEmpty() ? "No ID" : s.dongleId;
        boolean copy = id.toLowerCase(Locale.UK).contains("v2.1");
        if (s.dongleId.isEmpty() && s.dongleVolts.isEmpty()) btRow(rows, false, "ELM327", "No answer to ATZ / ATI · not an ELM327 dongle?", "");
        else btRow(rows, !copy, id.toUpperCase(Locale.UK).startsWith("ELM327") ? id : "ELM327 · " + id,
                (s.dongleVolts.isEmpty() ? "" : "Battery " + s.dongleVolts + " · ") + (copy ? "\"v2.1\" is usually a copy chip" : "looks like a real chip"), "");
        boolean noFi = s.fiReply.contains("?");
        if (noFi && s.ecuWoke && s.refused.isEmpty())
            btRow(rows, true, "NISSAN COMMANDS", "No fast-init command (copy chip), but its automatic start-up woke the E51", "");
        else if (noFi || !s.refused.isEmpty())
            btRow(rows, false, "NISSAN COMMANDS", "Refused: " + (s.refused.isEmpty() ? "" : s.refused + (noFi ? ", " : "")) + (noFi ? "ATFI (fast init)" : "") + " · can't talk to the E51", "");
        else btRow(rows, true, "NISSAN COMMANDS", "Fast init, 3-byte header, wake-up: all accepted", "");
        if (s.ecuWoke && !s.ecuPart.isEmpty()) btRow(rows, true, "ECU", "23710-" + s.ecuPart + " answered · suits your E51 · " + ((System.currentTimeMillis() - t0) / 100) / 10f + " s", "GOOD");
        else if (s.ecuWoke) btRow(rows, true, "ECU", "Woke, but no ID reply · try connecting anyway", "OK?");
        else btRow(rows, false, "ECU", (noFi ? "Neither fast init nor automatic start-up worked · this dongle won't do your E51" : "No answer · ignition on? (" + s.fiReply + ")"), "NO");
    }

    /** Android 10+ only lets an app come to the front from the background with this permission. */
    private boolean needsOverlay() { return Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(this); }

    private void askAddress() {
        final EditText h = field("IP address", host, false), p = field("Port", String.valueOf(port), false);
        p.setInputType(InputType.TYPE_CLASS_NUMBER);
        dialog("Dongle address").setView(box(h, p))
                .setPositiveButton("OK", new android.content.DialogInterface.OnClickListener() { @Override public void onClick(android.content.DialogInterface d, int w) {
                    String hs = h.getText().toString().trim();
                    if (!hs.isEmpty()) host = hs;
                    try { port = Integer.parseInt(p.getText().toString().trim()); } catch (NumberFormatException ignored) { }
                    prefs.edit().putString("host", host).putInt("port", port).apply();
                    showSettings();
                } })
                .setNeutralButton("Default", new android.content.DialogInterface.OnClickListener() { @Override public void onClick(android.content.DialogInterface d, int w) { host = "192.168.0.10"; port = 35000; prefs.edit().putString("host", host).putInt("port", port).apply(); showSettings(); } })
                .setNegativeButton("Cancel", null).show();
    }

    private void showDisplay() {
        int[] s = Theme.sun();
        String[][] rows = {
                {"AUTO", "Sunset / sunrise · sunset " + Theme.hhmm(s[1]) + ", sunrise " + Theme.hhmm(s[0])},
                {"SET TIMES", "Day from " + Theme.hhmm(Theme.dnDay) + " · night from " + Theme.hhmm(Theme.dnNight)},
                {"ALWAYS DAY", "Off-white text"},
                {"ALWAYS NIGHT", "Amber text"}};
        List<ObdView.Item> it = new ArrayList<>();
        for (int i = 0; i < 4; i++) it.add(new ObdView.Item(rows[i][0], rows[i][1], i == Theme.dnMode ? "ON" : "", i == Theme.dnMode));
        view.showPopup(ObdView.POP_DISPLAY, "DISPLAY", "表示", it, "Showing now: " + (Theme.night ? "Night colours" : "Day colours"));
    }

    void onDisplayMode(int m) {
        Theme.dnMode = m; Theme.saveDn(this);
        Theme.night = Theme.computeNight();
        showDisplay();
    }

    // ================================================================ misc

    private void step(int s, int st, String t) {
        view.stepState[s] = st; view.stepText[s] = t;
        if (view.page != ObdView.P_CONN && st == ObdSession.S_WORKING && !t.isEmpty()) view.barText = STEP_WORD[s] + ": " + t;
        refreshInfo();
        view.invalidate();
    }

    private static final String[] STEP_WORD = {"Wi-Fi", "Dongle", "ECU", "ECU ID"};

    /** CONNECTION page: ECU and dongle details. */
    private void refreshInfo() {
        ObdSession s = session != null ? session : lastSession;
        view.info.clear();
        if (s == null) { view.info.add(new String[] {"Status", running ? "Connecting…" : "Not connected · tap the red light to start"}); return; }
        int ok = 0, nu = 0;
        for (Param p : s.table) { if (p.state == Param.OK) ok++; else if (p.state == Param.NOT_USED) nu++; }
        view.info.add(new String[] {"ECU", s.ecuPart.isEmpty() ? "—" : "23710-" + s.ecuPart + (s.engineType.isEmpty() ? "" : " · " + s.engineType)});
        view.info.add(new String[] {"Protocol", s.protocol.isEmpty() ? "—" : s.protocol});
        view.info.add(new String[] {"Dongle", s.dongleId.isEmpty() ? "—" : s.dongleId + (s.stnId.isEmpty() ? " (clone)" : " · " + s.stnId)});
        view.info.add(new String[] {"Address", s.address.isEmpty() ? "—" : s.address});
        view.info.add(new String[] {"Readings", s.table.length == 0 ? "—" : ok + " live · " + nu + " not used · " + s.table.length + " in table"});
        view.info.add(new String[] {"Speed", s.rate > 0 ? String.format(Locale.UK, "%.1f readings/s", s.rate) : "—"});
        view.info.add(new String[] {"Speed fix", TripFeed.speedSamples < 30 && TripFeed.speedFactor == 1f ? "learning from GPS (steady 20 mph+)"
                : "car × " + Param.num(TripFeed.speedFactor, 2) + " (from GPS)"});
        view.info.add(new String[] {"Work support", s.routines.isEmpty() ? "—" : s.routines});
        view.info.add(new String[] {"Idle learn", s.iavlStatus.isEmpty() ? "—" : s.iavlStatus});
        view.info.add(new String[] {"Log", stamp.isEmpty() ? "—" : "Download/" + logName()});
    }

    private void bar(String s) { view.barText = s; view.invalidate(); }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    @Override public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_BACK) {
            if (view.back()) return true;
            if (running) { stopTapped(); finish(); return true; }
        }
        return super.onKeyDown(k, e);
    }

    @Override protected void onDestroy() {
        if (running) {
            if (session != null) session.stop();
            running = false;
            wifi.release();
            log.add("App closed");
            if (rec != null) { rec.close(); saveCsv(); }
            saveLog(true);
            stopService(new Intent(this, KeepService.class));
        }
        else if (pendingSave) saveLog(true);
        if (scanRx != null) try { unregisterReceiver(scanRx); } catch (Exception ignored) { }
        if (live == this) live = null;
        super.onDestroy();
    }

    /** Called by KeepService when the app is swiped away. */
    static void killedFromRecents() {
        MainActivity a = live;
        if (a != null && a.running) {
            if (a.session != null) a.session.stop();
            a.running = false;
            a.wifi.release();
            if (a.rec != null) { a.rec.close(); a.saveCsv(); }
            a.saveLog(true);
        }
    }

    // ObdView.Host START / STOP
    // ================================================================ ObdView.Host

    @Override public void onButton(int id) {
        switch (id) {
            case ObdView.B_LED:                       // red: connect · amber: still connecting (a tap must not cancel it) · green: stop
                if (!running) begin();
                else if (TripFeed.connected) stopTapped();
                else toast("Still connecting · hold the light to cancel");
                break;
            case ObdView.B_CANCEL: if (running) { log.add("Connect cancelled (light held)"); stopTapped(); } break;
            case ObdView.B_PAGES: showPages(); break;
            case ObdView.B_RESET: {
                Trips t = TripService.trips;
                if (t != null) { t.reset(view.tripTab, System.currentTimeMillis()); toast(Trips.NAMES[view.tripTab] + " reset"); }
                break;
            }
            case ObdView.B_COG: showSettings(); break;
            case ObdView.B_EXIT: {                     // stop, save, Wi-Fi back, close; the trip recorder keeps running
                if (running) { stopTapped(); finishRun("Closed with ✕"); }      // put Wi-Fi back now, not after the session thread ends
                else if (pendingSave) saveLog(true);
                finishAndRemoveTask();
                break;
            }
            case ObdView.B_LOG: onLog(); break;
            default: break;
        }
    }

    @Override public void onItem(int popup, int i) {
        switch (popup) {
            case ObdView.POP_PICK: onPick(i); break;
            case ObdView.POP_SETTINGS: onSetting(i); break;
            case ObdView.POP_DISPLAY: onDisplayMode(i); break;
            case ObdView.POP_PAGES: view.closePopup(); view.setPage(i); break;
            case ObdView.POP_CHOOSE: chooseTrend(i); break;
            case ObdView.POP_IAVL: iavlItem(i); break;
            case ObdView.POP_BT: onBtPick(i); break;
            default: break;
        }
    }

    @Override public void onTrip(int tab) {
        prefs.edit().putInt("trip_tab", tab).apply();
        view.invalidate();
    }

    @Override public void onPage(int page) {
        prefs.edit().putInt("page", page).apply();
        applyFocus();
    }

    private static final String[] DASH_IDS = {"1201", "121A", "1201", "1101", "1201", "121A"};
    private static final String[] DASH2_IDS = {"1103", "1209", "121A", "1117", "1209", "121A"};
    private static final String[] TRIP_IDS = {"121A", "1209", "1201", "121A", "1209", "1103"};
    private static final String[] FUEL_IDS = {"1123", "1124", "1118", "1119", "1125", "1126", "1118", "1119", "111A", "111B", "1206", "1207", "1135", "1163"};
    private static final String[] SNOW_IDS = {"1201", "121A", "120D", "1301", "1201", "121A", "120D", "120F"};
    private static final String[] IDLE_IDS = {"1201", "1201", "1201", "1209", "1201", "1201", "1201", "110A", "1201", "1201", "1201", "1117", "1201", "1201", "1201", "1223"};

    /** Tell the session which readings this page needs, so they refresh fastest. */
    private void applyFocus() {
        ObdSession s = session;
        if (s == null) return;
        switch (view.page) {
            case ObdView.P_DASH: s.focus = DASH_IDS; break;
            case ObdView.P_DASH2: s.focus = DASH2_IDS; break;
            case ObdView.P_TRIP: s.focus = TRIP_IDS; break;
            case ObdView.P_GAUGES: s.focus = view.gaugeIds.clone(); break;
            case ObdView.P_SWITCH: s.focus = Switches.ids(s.switchBytes); break;
            case ObdView.P_TRENDS: s.focus = ObdView.slotIds(view.slots); break;
            case ObdView.P_FUEL: s.focus = FUEL_IDS; break;
            case ObdView.P_IDLE: s.focus = IDLE_IDS; break;
            case ObdView.P_SNOW: s.focus = SNOW_IDS; break;
            default: s.focus = null;
        }
    }

    private void showPages() {
        String[][] p = {
                {"DASH 1", "Speed, RPM, coolant"},
                {"TRIP", "This trip, trip 1 and 2, week, month"},
                {"DASH 2", "Battery, economy, load"},
                {"GAUGES", "Nine gauges · tap one to change it"},
                {"TRENDS", "Live graphs · tap one to change it"},
                {"FUELLING", "Bank 1 against bank 2"},
                {"IDLE", "Idle steadiness, idle learn, A/C test, mark"},
                {"SWITCHES", "Ignition, P/N, brakes, A/C, fans, relays · on / off"},
                {"ALL DATA", "Every reading the ECU answers"},
                {"CONNECTION", "Wi-Fi, dongle, ECU, log"}};
        List<ObdView.Item> it = new ArrayList<>();
        for (int i = 0; i < p.length; i++) it.add(new ObdView.Item(p[i][0], p[i][1], i == view.page ? "SHOWING" : "", i == view.page));
        view.showPopup(ObdView.POP_PAGES, "PAGES", "画面", it, "Or swipe up / down to move between pages");
    }

    // ---------------------------------------------------------------- TRENDS chooser

    private int trendSlot;
    private final List<String[]> chooseIds = new ArrayList<>();
    private static final String[][] PAIRS = {{"1123", "1124", "A/F alpha · both banks"}, {"1125", "1126", "A/F alpha learned · both banks"},
            {"1118", "1119", "Front O2 · both banks"}, {"111A", "111B", "Rear O2 · both banks"}, {"1206", "1207", "Injector time · both banks"},
            {"1135", "1163", "Intake cam advance · both banks"}, {"1138", "1139", "Intake cam solenoid · both banks"}};

    private boolean chooseGauge;

    @Override public void onGauge(int slot) {
        chooseGauge = true; trendSlot = slot;
        chooseIds.clear();
        List<ObdView.Item> it = new ArrayList<>();
        for (Param p : view.table) if (p.state == Param.OK) { chooseIds.add(new String[] {p.id}); it.add(new ObdView.Item(p.name, ObdView.shownUnit(p), "", p.id.equals(view.gaugeIds[slot]))); }
        if (it.isEmpty()) { toast("Connect first so the app knows which readings your ECU has"); return; }
        view.showPopup(ObdView.POP_CHOOSE, "GAUGE " + (slot + 1), "ゲージ", it, "Scroll for more · tap outside to keep it");
    }

    @Override public void onTrend(int slot) {
        chooseGauge = false;
        trendSlot = slot;
        chooseIds.clear();
        List<ObdView.Item> it = new ArrayList<>();
        for (String[] pr : PAIRS) {
            Param a = view.find(pr[0]);
            if (a != null && a.state == Param.OK) { chooseIds.add(new String[] {pr[0], pr[1]}); it.add(new ObdView.Item(pr[2], "Two lines", "", false)); }
        }
        for (Param p : view.table) if (p.state == Param.OK) { chooseIds.add(new String[] {p.id}); it.add(new ObdView.Item(p.name, ObdView.shownUnit(p), "", false)); }
        if (it.isEmpty()) { toast("Connect first so the app knows which readings your ECU has"); return; }
        view.showPopup(ObdView.POP_CHOOSE, "GRAPH " + (slot + 1), "グラフ", it, "Scroll for more · tap outside to keep it");
    }

    private void chooseTrend(int i) {
        if (i < 0 || i >= chooseIds.size()) return;
        if (chooseGauge) {
            view.gaugeIds[trendSlot] = chooseIds.get(i)[0];
            prefs.edit().putString("gauges", android.text.TextUtils.join(",", view.gaugeIds)).apply();
            view.closePopup();
            applyFocus();
            return;
        }
        view.slots[trendSlot] = chooseIds.get(i);
        StringBuilder b = new StringBuilder();
        for (String[] s : view.slots) { if (b.length() > 0) b.append(';'); b.append(android.text.TextUtils.join(",", s)); }
        prefs.edit().putString("slots", b.toString()).apply();
        view.closePopup();
        applyFocus();
    }

    private void loadSlots() {
        String g = prefs.getString("gauges", "");
        if (!g.isEmpty()) { String[] ids = g.split(","); if (ids.length == 9) view.gaugeIds = ids; }
        String s = prefs.getString("slots", "");
        if (s.isEmpty()) return;
        String[] parts = s.split(";");
        if (parts.length != 4) return;
        for (int k = 0; k < 4; k++) view.slots[k] = parts[k].split(",");
    }

    // ---------------------------------------------------------------- IDLE page

    @Override public void onIdle(int i) {
        switch (i) {
            case 0: showIavl(); break;
            case 1: toast("Idle adjust comes once your Windows NDS comms log shows its commands"); break;
            case 2: acTest(); break;
            default: mark(); break;
        }
    }

    private void mark() {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.UK).format(new Date());
        if (!running) { toast("Not connected"); return; }
        log.add("MARK pressed (rough moment noted by the driver)");
        if (rec != null) rec.mark("MARK");
        view.markSub = "Marked " + t + " · tap again for another";
        toast("Marked " + t);
        view.invalidate();
    }

    // A/C test: 20 s baseline with A/C off, then 30 s with A/C on, compare idle.
    private int acStage;
    private float acBaseAvg, acBaseSwing;

    private float[] rpmStats(long ms) {
        Param p = view.find("1201");
        if (p == null) return null;
        long[] t = new long[Param.HIST]; float[] v = new float[Param.HIST];
        int n = p.history(System.currentTimeMillis() - ms, t, v);
        if (n < 5) return null;
        double s = 0; float mn = 1e9f, mx = -1e9f;
        for (int k = 0; k < n; k++) { s += v[k]; mn = Math.min(mn, v[k]); mx = Math.max(mx, v[k]); }
        return new float[] {(float) (s / n), (mx - mn) / 2f, n};
    }

    private void acTest() {
        if (!running) { toast("Connect first: tap the red light"); return; }
        if (acStage != 0) { acStage = 0; view.acSub = "Cancelled · tap to start again"; view.invalidate(); return; }
        acStage = 1;
        view.acSub = "A/C OFF · measuring 20 s…";
        log.add("A/C test: baseline (A/C off) started");
        if (rec != null) rec.mark("AC_TEST_BASELINE");
        view.invalidate();
        view.postDelayed(new Runnable() { @Override public void run() {
            if (acStage != 1 || !running) return;
            float[] b = rpmStats(20000);
            if (b == null) { acStage = 0; view.acSub = "Not enough RPM readings"; view.invalidate(); return; }
            acBaseAvg = b[0]; acBaseSwing = b[1];
            acStage = 2;
            view.acSub = "Switch A/C ON now · 30 s…";
            toast("Switch the A/C ON now");
            log.add(String.format(Locale.UK, "A/C test: baseline %.0f rpm ± %.0f; asked for A/C ON", acBaseAvg, acBaseSwing));
            if (rec != null) rec.mark("AC_ON");
            view.invalidate();
            view.postDelayed(new Runnable() { @Override public void run() {
                if (acStage != 2 || !running) return;
                float[] a = rpmStats(25000);
                acStage = 0;
                if (a == null) { view.acSub = "Not enough RPM readings"; view.invalidate(); return; }
                String res = String.format(Locale.UK, "A/C on: %+.0f rpm, ± %.0f (off ± %.0f)", a[0] - acBaseAvg, a[1], acBaseSwing);
                view.acSub = res + " · A/C off now";
                toast("Done · you can switch the A/C off");
                log.add("A/C test result: " + res);
                if (rec != null) rec.mark("AC_TEST_DONE");
                view.invalidate();
            } }, 30000);
        } }, 20000);
    }

    // IDLE LEARN: live checks of the conditions in Nissan's procedure, then confirm.
    private boolean iavlBusy;

    private final Runnable iavlRefresh = new Runnable() { @Override public void run() { if (view.popup == ObdView.POP_IAVL) { showIavl(); view.postDelayed(this, 700); } } };

    private boolean[] iavlChecks(List<ObdView.Item> it) {
        Param bat = view.find("1103"), cool = view.find("1101"), spd = view.find("121A"), rpm = view.find("1201"), tps = view.find("120F");
        boolean b = bat != null && bat.reads > 0 && bat.value > 12.9f;
        boolean c = cool != null && cool.reads > 0 && cool.value >= 70 && cool.value <= 100;
        boolean s = spd == null || (spd.reads > 0 && spd.value < 1);
        boolean r = rpm != null && rpm.reads > 0 && rpm.value > 450 && rpm.value < 1000;
        boolean t = tps == null || tps.reads == 0 || tps.value < 1.0f;
        if (it != null) {
            it.add(new ObdView.Item("Battery over 12.9 V", bat != null && bat.reads > 0 ? bat.text + " V" : "no reading", b ? "OK" : "WAIT", false));
            it.add(new ObdView.Item("Coolant 70–100 °C", cool != null && cool.reads > 0 ? cool.text + " °C" : "no reading", c ? "OK" : "WAIT", false));
            it.add(new ObdView.Item("Stopped, engine idling", (spd != null && spd.reads > 0 ? Math.round(Units.speed(spd.value * TripFeed.speedFactor)) + " " + Units.speedUnit() + " · " : "") + (rpm != null && rpm.reads > 0 ? Math.round(rpm.value) + " rpm" : "no RPM"), s && r ? "OK" : "WAIT", false));
            it.add(new ObdView.Item("Foot off the pedal", "Throttle closed", t ? "OK" : "WAIT", false));
            it.add(new ObdView.Item("You check", "P or N · A/C, headlights, demister off · wheels straight · gearbox warm", "", false));
        }
        return new boolean[] {b && c && s && r && t};
    }

    private void showIavl() {
        if (!running || session == null) { toast("Connect first: tap the red light"); return; }
        if (iavlBusy) { toast("Idle learn is running"); return; }
        List<ObdView.Item> it = new ArrayList<>();
        boolean ok = iavlChecks(it)[0];
        it.add(new ObdView.Item(ok ? "START IDLE LEARN" : "WAITING FOR CONDITIONS", ok ? "Takes up to a minute · don't touch anything" : "Starts once every line says OK", "", ok));
        boolean first = view.popup != ObdView.POP_IAVL;
        view.showPopup(ObdView.POP_IAVL, "IDLE LEARN", "アイドル", it, "Nissan's Idle Air Volume Learn · ECU reports it " + (session.iavlStatus.isEmpty() ? "?" : session.iavlStatus));
        if (first) view.postDelayed(iavlRefresh, 700);
    }

    private void iavlItem(int i) {
        if (i != 5) return;
        if (!iavlChecks(null)[0]) { toast("Waiting for every line to say OK"); return; }
        view.closePopup();
        iavlBusy = true;
        view.iavlSub = "Starting…";
        if (rec != null) rec.mark("IAVL_START");
        session.job = ObdSession.JOB_IAVL;
        view.invalidate();
    }
}
