package com.elgrand.menu;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import org.json.JSONArray;

final class Prefs {
    static final String TITLE = "title", CLOCK24 = "clock24", NOWPLAYING = "nowplaying";
    static final String AUTO_BOOT = "auto_boot", AUTO_HOME = "auto_home", AUTO_HOME_DELAY = "auto_home_delay",
            AUTO_WAKE = "auto_wake", AUTO_WAKE_MIN = "auto_wake_min", AUTO_NP = "auto_np_secs";  // 0 = off
    static final String VU_SENS = "vu_sens";   // 0 low, 1 normal, 2 high
    static final String VU_MODE = "vu_mode";   // 0 = live level, 1 = animated, 2 = off
    static final String MEDIA_THEME = "media_theme";   // 1 = orange read-out style, 2 = grey FM style
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("elg", Context.MODE_PRIVATE); }
    static String s(Context c, String k, String d) { return sp(c).getString(k, d); }
    static boolean b(Context c, String k, boolean d) { return sp(c).getBoolean(k, d); }
    static int i(Context c, String k, int d) { return sp(c).getInt(k, d); }
    static void put(Context c, String k, String v) { sp(c).edit().putString(k, v).apply(); }
    static void put(Context c, String k, boolean v) { sp(c).edit().putBoolean(k, v).apply(); }
    static void put(Context c, String k, int v) { sp(c).edit().putInt(k, v).apply(); }
    static void remove(Context c, String k) { sp(c).edit().remove(k).apply(); }

    // ---------- hidden apps ----------
    static Set<String> hidden(Context c) {
        Set<String> out = new HashSet<>();
        try { JSONArray a = new JSONArray(s(c, "hidden", "[]")); for (int i = 0; i < a.length(); i++) out.add(a.getString(i)); }
        catch (Exception ignored) { }
        return out;
    }
    static boolean isHidden(Context c, ComponentName cn) { return hidden(c).contains(cn.flattenToString()); }
    static void setHidden(Context c, ComponentName cn, boolean hide) {
        Set<String> h = hidden(c);
        if (hide) h.add(cn.flattenToString()); else h.remove(cn.flattenToString());
        JSONArray a = new JSONArray(); for (String x : h) a.put(x);
        put(c, "hidden", a.toString());
    }

    // ---------- auto-start list: in order, each with a delay in seconds ----------
    static final class Auto { ComponentName cn; int delay; Auto(ComponentName cn, int d) { this.cn = cn; delay = d; } }
    static List<Auto> autos(Context c) {
        List<Auto> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(s(c, "autos", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONArray e = a.getJSONArray(i);
                ComponentName cn = ComponentName.unflattenFromString(e.getString(0));
                if (cn != null) out.add(new Auto(cn, e.getInt(1)));
            }
        } catch (Exception ignored) { }
        return out;
    }
    static void setAutos(Context c, List<Auto> list) {
        JSONArray a = new JSONArray();
        for (Auto x : list) { JSONArray e = new JSONArray(); e.put(x.cn.flattenToString()); e.put(x.delay); a.put(e); }
        put(c, "autos", a.toString());
    }
    static void addAuto(Context c, ComponentName cn) {
        List<Auto> l = autos(c);
        for (Auto x : l) if (x.cn.getPackageName().equals(cn.getPackageName())) return;
        int d = l.isEmpty() ? 5 : l.get(l.size() - 1).delay + 5;
        l.add(new Auto(cn, d)); setAutos(c, l);
    }
}
