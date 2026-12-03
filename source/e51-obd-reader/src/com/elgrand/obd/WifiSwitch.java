package com.elgrand.obd;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.Locale;

/**
 * Moves Wi-Fi to the dongle on START and back on STOP, without asking (PX5, Android 10).
 *  ON  : older WifiManager calls (allowed because targetSdk is 28): add the dongle network, switch to it;
 *        on STOP remove it again and Android rejoins the network it had before (hotspot / home).
 *  OFF : use whatever Wi-Fi is connected now.
 */
final class WifiSwitch {
    static final int ON = 0, OFF = 1;
    static final String[] NAMES = {"ON", "OFF"};

    interface Cb {
        void onConnected(Network net, String how);
        void onFailed(String why);
        void onStatus(String s);
    }

    private final Context ctx;
    private final WifiManager wm;
    private final ConnectivityManager cm;
    private final ObdLog log;
    private final Handler h = new Handler(Looper.getMainLooper());

    private int addedId = -1, savedId = -1, prevId = -1;   // network we added · dongle network already saved in Android · the one we came from
    private boolean done;
    String previousSsid = "";

    WifiSwitch(Context c, ObdLog log) {
        ctx = c.getApplicationContext();
        wm = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
        cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        this.log = log;
    }

    static String unquote(String s) {
        if (s == null) return "";
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) return s.substring(1, s.length() - 1);
        if (s.equals("<unknown ssid>")) return "";
        return s;
    }

    String currentSsid() {
        try {
            WifiInfo i = wm.getConnectionInfo();
            return i == null ? "" : unquote(i.getSSID());
        } catch (Exception e) { return ""; }
    }

    String currentDetails() {
        try {
            WifiInfo i = wm.getConnectionInfo();
            if (i == null) return "none";
            return "SSID " + unquote(i.getSSID()) + ", BSSID " + i.getBSSID() + ", " + i.getRssi() + " dBm, "
                    + i.getFrequency() + " MHz, link " + i.getLinkSpeed() + " Mbps, our IP " + ip(i.getIpAddress());
        } catch (Exception e) { return "unavailable (" + e + ")"; }
    }

    static String ip(int a) {
        return String.format(Locale.UK, "%d.%d.%d.%d", a & 255, (a >> 8) & 255, (a >> 16) & 255, (a >> 24) & 255);
    }

    /** The Wi-Fi network object currently up, if any. */
    Network wifiNetwork() {
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return n;
        }
        return null;
    }

    /** Gateway of the network (the dongle is normally the gateway). */
    String gateway(Network n) {
        try {
            if (n != null) {
                LinkProperties lp = cm.getLinkProperties(n);
                if (lp != null) for (RouteInfo r : lp.getRoutes()) {
                    InetAddress g = r.getGateway();
                    if (g instanceof Inet4Address && !g.isAnyLocalAddress()) return g.getHostAddress();
                }
            }
            int g = wm.getDhcpInfo().gateway;
            if (g != 0) return ip(g);
        } catch (Exception ignored) { }
        return "";
    }

    void connect(final String ssid, final String pass, int mode, final Cb cb) {
        done = false;
        previousSsid = currentSsid();
        savedId = -1;
        prevId = previousSsid.isEmpty() ? -1 : configId(previousSsid);
        log.add("Wi-Fi before: " + currentDetails());
        log.add("Switch mode " + NAMES[mode] + ", dongle \"" + ssid + "\"" + (pass.isEmpty() ? " (open)" : " (password set)") + ", Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        if (!wm.isWifiEnabled()) {
            log.add("Wi-Fi is off; turning it on");
            try { wm.setWifiEnabled(true); } catch (Exception e) { log.add("setWifiEnabled failed: " + e); }
        }
        if (mode == OFF || ssid.isEmpty() || ssid.equals(previousSsid)) {
            Network n = wifiNetwork();
            if (n == null) { cb.onFailed("Wi-Fi not connected"); return; }
            log.add(ssid.equals(previousSsid) ? "Already on the dongle's Wi-Fi" : "Switching off; using the current Wi-Fi");
            previousSsid = "";
            cb.onConnected(n, "current Wi-Fi");
            return;
        }
        silent(ssid, pass, cb);     // the PX5 (Android 10) switches without asking: no system pop-up, ever
    }

    // ------------------------------------------------------------ silent (legacy)

    @SuppressWarnings("deprecation")
    private void silent(final String ssid, final String pass, final Cb cb) {
        cb.onStatus("Joining " + ssid + "…");
        WifiConfiguration c = new WifiConfiguration();
        c.SSID = "\"" + ssid + "\"";
        if (pass.isEmpty()) c.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
        else c.preSharedKey = "\"" + pass + "\"";
        int id = -1;
        try { id = wm.addNetwork(c); } catch (Exception e) { log.add("addNetwork error: " + e); }
        log.add("addNetwork -> " + id);
        if (id >= 0) addedId = id;
        else {
            // Android won't let an app add a network it already has saved from elsewhere (e.g. joined by hand in
            // Android's Wi-Fi settings): use that saved one instead.
            id = configId(ssid);
            log.add("Saved network for " + ssid + " -> " + id);
            if (id >= 0) savedId = id;
        }
        boolean en = false;
        if (id >= 0) {
            try { en = wm.enableNetwork(id, true); wm.reconnect(); } catch (Exception e) { log.add("enableNetwork error: " + e); }
            log.add("enableNetwork -> " + en);
        }
        if (id < 0 || !en) {
            cb.onFailed("Android refused the switch · forget " + ssid + " in Android's Wi-Fi settings, then tap the red light");
            return;
        }
        final long t0 = System.currentTimeMillis();
        h.post(new Runnable() {
            private long lastLog;
            @Override public void run() {
                if (done) return;
                long el = System.currentTimeMillis() - t0;
                if (el - lastLog >= 3000) {                 // step-by-step trace of the join, for the log
                    lastLog = el;
                    String sup = "?";
                    try { sup = String.valueOf(wm.getConnectionInfo().getSupplicantState()); } catch (Exception ignored) { }
                    log.add("Joining… " + (el / 1000) + " s: " + sup + " · " + currentDetails());
                    cb.onStatus("Joining " + ssid + "… " + (el / 1000) + " s · " + sup.toLowerCase(Locale.UK));
                }
                Network n = wifiNetwork();
                if (ssid.equals(currentSsid()) && n != null && !gateway(n).isEmpty()) {
                    log.add("Joined " + ssid + " in " + (System.currentTimeMillis() - t0) + " ms: " + currentDetails());
                    cb.onConnected(n, "silent switch");
                } else if (System.currentTimeMillis() - t0 > 25000) {
                    log.add("Timed out joining " + ssid + "; now on: " + currentDetails());
                    cb.onFailed("Couldn't join " + ssid);
                } else h.postDelayed(this, 500);
            }
        });
    }

    int addedId() { return addedId; }

    /** Network id Android has saved for this name, or -1. */
    @SuppressWarnings("deprecation")
    private int configId(String ssid) {
        try {
            java.util.List<WifiConfiguration> l = wm.getConfiguredNetworks();
            if (l != null) for (WifiConfiguration w : l) if (w.SSID != null && w.SSID.equals("\"" + ssid + "\"")) return w.networkId;
        } catch (Exception e) { log.add("getConfiguredNetworks error: " + e); }
        return -1;
    }

    @SuppressWarnings("deprecation")
    private void forgetAdded() {
        if (addedId >= 0) {
            try { wm.disableNetwork(addedId); wm.removeNetwork(addedId); } catch (Exception ignored) { }
            log.add("Removed the dongle network we added (id " + addedId + ")");
            addedId = -1;
        }
    }

    // ------------------------------------------------------------ back to normal

    /** Undo whatever connect() did. Returns a short description for the screen. */
    String release() {
        done = true;
        h.removeCallbacksAndMessages(null);
        String how = "";
        try { cm.bindProcessToNetwork(null); } catch (Exception ignored) { }
        if (addedId >= 0) {
            forgetAdded();
            how = "removed the dongle network";
        } else if (savedId >= 0) {
            try { wm.disableNetwork(savedId); } catch (Exception ignored) { }
            log.add("Left the saved dongle network (id " + savedId + ") in place");
            savedId = -1;
            how = "left the dongle network";
        }
        if (!how.isEmpty()) {
            if (prevId >= 0) { try { log.add("enableNetwork(" + previousSsid + ") -> " + wm.enableNetwork(prevId, true)); } catch (Exception ignored) { } }
            try { wm.reconnect(); } catch (Exception ignored) { }
            how += " and reconnected";
        }
        if (!how.isEmpty()) log.add("Wi-Fi back: " + how + "; expecting " + (previousSsid.isEmpty() ? "the usual network" : previousSsid));
        final String prev = previousSsid;
        if (!how.isEmpty()) {
            final long t0 = System.currentTimeMillis();
            h.postDelayed(new Runnable() { @Override public void run() {
                String now = currentSsid();
                long s = (System.currentTimeMillis() - t0) / 1000;
                boolean back = !now.isEmpty() && (prev.isEmpty() || prev.equals(now));
                if (back) { log.add("Wi-Fi back after " + s + " s: " + currentDetails()); return; }
                if (s >= 30) { log.add("Wi-Fi 30 s after STOP: " + currentDetails() + (prev.isEmpty() ? "" : "  (expected " + prev + ")")); return; }
                h.postDelayed(this, 2000);
            } }, 2000);
        }
        return previousSsid;
    }
}
