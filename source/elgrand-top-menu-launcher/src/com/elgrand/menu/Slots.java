package com.elgrand.menu;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;
import java.util.List;
import java.util.Locale;

/** The six home buttons: which app each opens and what it is called. */
final class Slots {
    static final int N = 6;
    static final String APPS = "@apps";
    static final String[] DEF_LABEL = {"RADIO", "VIDEO", "YOUTUBE", "PLAYSTATION", "ANDROID AUTO", "APPS"};
    static final int[] ICON = {R.drawable.ic3_radio, R.drawable.ic3_video, R.drawable.ic3_tube, R.drawable.ic3_game, R.drawable.ic3_nav, R.drawable.ic3_apps};   // v5.8: button 5 = ANDROID AUTO (blue nav arrow)
    // Used once to pre-fill empty buttons with an installed app that looks right.
    static final String[][] KEYWORDS = {
            {"radio garden", "radiogarden", "tunein", "radioplayer", "internet radio", "radio"},
            {"vlc", "kodi", "mx player", "plex", "jellyfin", "video player", "video"},
            {"smarttube", "youtube"},
            {"ps remote play", "remoteplay", "remote play", "playstation", "chiaki", "pxplay"},
            {"open headunit", "openheadunit", "headunit", "andrerinas", "android auto", "androidauto"},
            {}
    };

    static String app(Context c, int i) { return Prefs.s(c, "app" + i, i == 5 ? APPS : null); }
    static String label(Context c, int i) { return Prefs.s(c, "label" + i, DEF_LABEL[i]); }

    static void setApp(Context c, int i, String v) {
        Prefs.sp(c).edit().putString("app" + i, v).putBoolean("set" + i, true).apply();
    }
    static void reset(Context c, int i) {
        Prefs.sp(c).edit().remove("app" + i).remove("label" + i).remove("set" + i).apply();
    }

    static String describe(Context c, int i) {
        String v = app(c, i);
        if (v == null) return "Not set";
        if (APPS.equals(v)) return "App list";
        ComponentName cn = ComponentName.unflattenFromString(v);
        String l = cn == null ? null : Apps.label(c, cn);
        return l == null ? "Not installed" : l;
    }

    static void open(Activity a, int i) {
        String v = app(a, i);
        // v5.5: RADIO (button 1) - if its app is already open and playing / paused, go to the Media screen instead
        if (i == 0 && v != null && !APPS.equals(v)) {
            ComponentName rc = ComponentName.unflattenFromString(v);
            if (rc != null && MediaWatcher.active(a, rc.getPackageName())) { a.startActivity(new Intent(a, NowPlayingActivity.class)); return; }
        }
        if (v == null) { AppsActivity.pick(a, i); return; }
        if (APPS.equals(v)) { a.startActivity(new Intent(a, AppsActivity.class)); return; }
        ComponentName cn = ComponentName.unflattenFromString(v);
        if (cn == null || !Apps.launch(a, cn)) {
            Toast.makeText(a, "That app isn't installed any more — choose another", Toast.LENGTH_LONG).show();
            AppsActivity.pick(a, i);
        }
    }

    /** v5.8: button 5 is ANDROID AUTO again. Once only: if it was filled in automatically (not chosen by the user), clear it so it is re-filled with Open Headunit. */
    static void migrate(Context c) {
        if (Prefs.b(c, "mig58", false)) return;
        android.content.SharedPreferences.Editor e = Prefs.sp(c).edit().putBoolean("mig58", true);
        if (!Prefs.b(c, "set4", false)) e.remove("app4");
        e.apply();
    }

    /** Fill buttons the user has never set with a matching installed app. */
    static boolean autoAssign(Context c, List<Apps.Entry> list) {
        migrate(c);
        boolean changed = false;
        for (int i = 0; i < 5; i++) {
            if (Prefs.b(c, "set" + i, false) || app(c, i) != null) continue;
            Apps.Entry best = null;
            for (String k : KEYWORDS[i]) {
                for (Apps.Entry e : list) {
                    String l = e.label.toLowerCase(Locale.ROOT), p = e.cn.getPackageName().toLowerCase(Locale.ROOT);
                    if (i == 2 && (l.contains("music") || l.contains("kids") || l.contains("studio"))) continue;
                    if (l.contains(k) || p.contains(k.replace(" ", ""))) {
                        if (best == null || e.label.length() < best.label.length()) best = e;
                    }
                }
                if (best != null) break;
            }
            if (best != null) { Prefs.put(c, "app" + i, best.cn.flattenToString()); changed = true; }
        }
        return changed;
    }
}
