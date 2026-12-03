package com.elgrand.menu;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.List;
import java.util.Set;

/** Launcher settings. The first page is a menu of big buttons (like 情報); each leads to a list
 *  laid out like 車両状態設定 — a row per setting with a value box, description in the orange bar. */
public class SettingsActivity extends Activity {
    static final String EXTRA_PAGE = "page";
    static final String P_MENU = "menu", P_BUTTONS = "buttons", P_AUTO = "auto", P_HIDDEN = "hidden",
            P_DISPLAY = "display", P_SYSTEM = "system", P_ABOUT = "about", P_SAVER = "saver", P_PICK = "pickvideo";
    private String page;
    private LinearLayout list;
    private PagedGrid menuGrid;
    private InfoBar hint;
    private float u;
    private int focusIndex = 0;
    private boolean askedPerm;
    private java.io.File pickDir;   // video chooser: current folder (null = list of drives)

    static void open(Activity a, String page) { a.startActivity(new Intent(a, SettingsActivity.class).putExtra(EXTRA_PAGE, page)); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        page = getIntent().getStringExtra(EXTRA_PAGE);
        if (page == null) page = P_MENU;
        u = Style.u(this);
        if (Style.homeTs <= 0) Style.homeTs = Prefs.sp(this).getFloat("home_ts", 0);
        int mx = (int) (getResources().getDisplayMetrics().widthPixels * 0.055f);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Style.bg(this));
        root.setPadding(mx, 0, mx, (int) (16 * u));
        root.addView(new HeaderView(this, title(), false), new LinearLayout.LayoutParams(-1, (int) (Style.HEADER_H * u)));

        if (P_MENU.equals(page)) {
            menuGrid = new PagedGrid(this);   // the same 2 x 3 plates as the home screen
            root.addView(menuGrid, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            ScrollView sv = new ScrollView(this);   // settings lists: rows, scrolling up / down
            sv.setVerticalScrollBarEnabled(false);
            list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            sv.addView(list);
            root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        hint = new InfoBar(this, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int) ((Style.BAR_H + 4) * u));
        lp.topMargin = (int) (19 * u);
        root.addView(hint, lp);
        setContentView(root);
    }

    private String title() {
        switch (page) {
            case P_BUTTONS: return "HOME BUTTONS";
            case P_AUTO: return "AUTO-START";
            case P_HIDDEN: return "HIDDEN APPS";
            case P_DISPLAY: return "DISPLAY";
            case P_SYSTEM: return "SYSTEM";
            case P_ABOUT: return "ABOUT";
            case P_SAVER: return "SCREENSAVER";
            case P_PICK: return "CHOOSE VIDEO";
            default: return "SETTINGS";
        }
    }

    @Override protected void onResume() {
        super.onResume(); Style.immersive(this);
        build();
        Apps.load(this, new Apps.Done() { public void loaded(List<Apps.Entry> l) { build(); } });
    }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) Style.immersive(this); }

    // ------------------------------------------------------------------ building

    private void build() {
        View f = getCurrentFocus();
        android.view.ViewGroup g = holder();
        if (f != null && f.getParent() == g) focusIndex = g.indexOfChild(f);
        g.removeAllViews();
        switch (page) {
            case P_MENU: buildMenu(); break;
            case P_BUTTONS: buildButtons(); break;
            case P_AUTO: buildAuto(); break;
            case P_HIDDEN: buildHidden(); break;
            case P_DISPLAY: buildDisplay(); break;
            case P_SYSTEM: buildSystem(); break;
            case P_SAVER: buildSaver(); break;
            case P_PICK: buildPick(); break;
            default: buildAbout();
        }
        if (g.getChildCount() > 0) g.getChildAt(Math.min(focusIndex, g.getChildCount() - 1)).requestFocus();
    }
    private android.view.ViewGroup holder() { return menuGrid != null ? menuGrid : list; }

    private void menuItem(String label, int icon, final String desc, final String target) {
        NButton b = new NButton(this).label(label).icon(Style.pixel3d(this, icon));
        b.textFrac = 0.41f; b.matchHome = true;
        describe(b, desc);
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { open(SettingsActivity.this, target); } });
        menuGrid.addView(b);
    }

    private void row(String name, String value, final String desc, final Runnable act) {
        final NButton r = new NButton(this);
        r.textFrac = 0.41f; r.matchHome = true;
        r.label(name); r.value = value;
        describe(r, desc);
        if (act != null) r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            focusIndex = list.indexOfChild(r); act.run();
        }});
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Style.homeH(this));   // same height as home buttons
        lp.bottomMargin = Style.homeGap(this);
        list.addView(r, lp);
    }

    private void describe(View v, final String desc) {
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View x, boolean f) { if (f) hint.setText(desc); } });
        v.setOnTouchListener(new View.OnTouchListener() { public boolean onTouch(View x, MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) hint.setText(desc);
            return false;
        }});
    }

    private static String onOff(boolean b) { return b ? "ON" : "OFF"; }
    private boolean b(String k, boolean d) { return Prefs.b(this, k, d); }
    private void toggle(String k, boolean d) { Prefs.put(this, k, !Prefs.b(this, k, d)); build(); }
    private Runnable toggler(final String k, final boolean d) { return new Runnable() { public void run() { toggle(k, d); } }; }

    // ------------------------------------------------------------------ pages

    private void buildMenu() {
        menuItem("HOME BUTTONS", R.drawable.ic3_buttons, "Choose the app behind each home screen button, or rename it", P_BUTTONS);
        menuItem("AUTO-START", R.drawable.ic3_power, "Apps to open by themselves after power-on or waking up", P_AUTO);
        menuItem("HIDDEN APPS", R.drawable.ic3_hidden, "Hide apps you don't use from the Apps screen", P_HIDDEN);
        menuItem("DISPLAY", R.drawable.ic3_display, "Title, clock, now-playing bar and Media screen style", P_DISPLAY);
        menuItem("SYSTEM", R.drawable.ic3_gear, "Default home app, permissions and Android settings", P_SYSTEM);
        menuItem("SCREENSAVER", R.drawable.ic3_saver, "A video of your own when the box's screensaver starts - the music keeps playing", P_SAVER);
        hint.setText("Select a menu item");
        NButton about = hint.setSide(Style.pixel3d(this, R.drawable.ic3_info), new View.OnClickListener() { public void onClick(View v) { open(SettingsActivity.this, P_ABOUT); } });
        describe(about, "About: version and credits");   // v5.3: ABOUT moved to the bar so all six menu buttons fit on one page
    }

    private void buildButtons() {
        for (int i = 0; i < Slots.N; i++) {
            final int s = i;
            row("Button " + (s + 1) + ":  " + Slots.label(this, s), Slots.describe(this, s),
                "Choose the app, rename the button, or reset it", new Runnable() { public void run() { slotMenu(s); } });
        }
        hint.setText("Tip: you can also long-press a button on the home screen");
    }

    private void buildAuto() {
        row("Auto-start after power-on", onOff(b(Prefs.AUTO_BOOT, true)),
            "Opens the apps below automatically when the box starts up", toggler(Prefs.AUTO_BOOT, true));
        final List<Prefs.Auto> autos = Prefs.autos(this);
        for (int i = 0; i < autos.size(); i++) {
            final int idx = i;
            Prefs.Auto a = autos.get(i);
            String l = Apps.label(this, a.cn);
            row((i + 1) + ".  " + (l == null ? a.cn.getPackageName() : l), "after " + a.delay + " s",
                "Apps with the same delay open in list order. Tap to change delay, order or remove",
                new Runnable() { public void run() { autoMenu(idx); } });
        }
        row("+  Add app", "›", "Choose another app to open automatically",
            new Runnable() { public void run() { AppsActivity.pickAuto(SettingsActivity.this); } });
        row("Return to home screen afterwards", onOff(b(Prefs.AUTO_HOME, true)),
            "Comes back to this home screen once the apps have started (ignored while Show Media screen is on)",
            toggler(Prefs.AUTO_HOME, true));
        row("Return after", Prefs.i(this, Prefs.AUTO_HOME_DELAY, 3) + " s",
            "How long after the last app opens before returning home",
            new Runnable() { public void run() { chooseInt(Prefs.AUTO_HOME_DELAY, "Return after", new int[]{1, 2, 3, 5, 8, 10, 15, 20, 30}, " s"); } });
        final int np = Prefs.i(this, Prefs.AUTO_NP, 0);
        row("Show Media screen", np == 0 ? "OFF" : (np >= 60 && np % 60 == 0 ? "after " + np / 60 + " min" : "after " + np + " s"),
            "Switches to the MEDIA screen this long after power-on (and after waking, if that is on). Replaces return to home",
            new Runnable() { public void run() {
                final int[] vals = {0, 5, 10, 15, 20, 30, 45, 60, 90, 120};
                String[] o = new String[vals.length];
                for (int i = 0; i < vals.length; i++) o[i] = vals[i] == 0 ? "OFF" : vals[i] < 60 ? vals[i] + " s" : (vals[i] % 60 == 0 ? vals[i] / 60 + " min" : vals[i] + " s");
                NDialog.choose(SettingsActivity.this, "Show Media screen after", o, new NDialog.Choice() {
                    public void chose(int w) { Prefs.put(SettingsActivity.this, Prefs.AUTO_NP, vals[w]); build(); }
                });
            }});
        row("Also run after waking from sleep", onOff(b(Prefs.AUTO_WAKE, false)),
            "For boxes that sleep instead of switching off when the ignition goes off",
            toggler(Prefs.AUTO_WAKE, false));
        row("Only if screen was off for at least", Prefs.i(this, Prefs.AUTO_WAKE_MIN, 10) + " min",
            "Stops it re-running after a quick stop (e.g. fuel)",
            new Runnable() { public void run() { chooseInt(Prefs.AUTO_WAKE_MIN, "Screen off for at least", new int[]{1, 2, 5, 10, 15, 20, 30, 60}, " min"); } });
        row("Display over other apps", overlayOk() ? "ALLOWED" : "NEEDED",
            "Newer Android only lets a launcher open apps in the background with this permission",
            new Runnable() { public void run() { requestOverlay(); } });
        row("Test auto-start now", "›", "Runs the whole sequence now",
            new Runnable() { public void run() { AutoStart.run(SettingsActivity.this, true); } });
        if (focusIndex == 0) hint.setText("Apps open in order, each after its delay");
    }

    private void buildHidden() {
        List<Apps.Entry> apps = Apps.cached();
        if (apps == null) { hint.setText("Loading apps…"); return; }
        Set<String> h = Prefs.hidden(this);
        for (final Apps.Entry e : apps) {
            final boolean hid = h.contains(e.cn.flattenToString());
            row(e.label, hid ? "HIDDEN" : "SHOWN", "Tap to " + (hid ? "show " : "hide ") + e.label + " on the Apps screen",
                new Runnable() { public void run() { Prefs.setHidden(SettingsActivity.this, e.cn, !hid); build(); } });
        }
        if (focusIndex == 0) hint.setText(h.size() + " hidden  ·  hidden apps can still be used on home buttons and auto-start");
    }

    private void buildDisplay() {
        row("Home screen title", Prefs.s(this, Prefs.TITLE, "MEDIA"),
            "The orange heading on the home screen, e.g. MEDIA, TV, ELGRAND or ホーム",
            new Runnable() { public void run() {
                NDialog.input(SettingsActivity.this, "Title", Prefs.s(SettingsActivity.this, Prefs.TITLE, "MEDIA"), new NDialog.Text() {
                    public void entered(String s) {
                        if (s.length() == 0) Prefs.remove(SettingsActivity.this, Prefs.TITLE); else Prefs.put(SettingsActivity.this, Prefs.TITLE, s);
                        build();
                    }});
            }});
        row("24-hour clock", onOff(b(Prefs.CLOCK24, DateFormat.is24HourFormat(this))),
            "Switches the clock between 24-hour and 12-hour", toggler(Prefs.CLOCK24, DateFormat.is24HourFormat(this)));
        final int mt = Prefs.i(this, Prefs.MEDIA_THEME, 1);
        row("Media screen style", mt == 2 ? "2 · GREY" : "1 · ORANGE",
            "1: orange read-out boxes (燃費情報 style)   2: grey panels (FM 一般情報 style)",
            new Runnable() { public void run() { Prefs.put(SettingsActivity.this, Prefs.MEDIA_THEME, mt == 2 ? 1 : 2); build(); } });
        final int dm = DayNight.mode(this);
        int[] sun = DayNight.sun(this, java.util.Calendar.getInstance());
        String dmv = dm == DayNight.AUTO_SUN ? "SUNSET" : dm == DayNight.AUTO_TIMES ? "TIMES" : dm == DayNight.ALWAYS_DAY ? "DAY" : "NIGHT";
        row("Button text day / night", dmv,
            "Off-white by day, orange at night. SUNSET today: day " + DayNight.hhmm(sun[0]) + ", night " + DayNight.hhmm(sun[1]),
            new Runnable() { public void run() { Prefs.put(SettingsActivity.this, DayNight.MODE, (dm + 1) % 4); DayNight.reset(); build(); } });
        if (dm == DayNight.AUTO_TIMES) {
            final int da = Prefs.i(this, DayNight.DAY_AT, 7 * 60), na = Prefs.i(this, DayNight.NIGHT_AT, 19 * 60);
            row("Day starts at", DayNight.hhmm(da), "White lettering from this time",
                new Runnable() { public void run() { pickTime(DayNight.DAY_AT, "Day starts at", 4 * 60, 11 * 60); } });
            row("Night starts at", DayNight.hhmm(na), "Orange lettering from this time",
                new Runnable() { public void run() { pickTime(DayNight.NIGHT_AT, "Night starts at", 15 * 60, 22 * 60); } });
        }
        final int vm = Prefs.i(this, Prefs.VU_MODE, 0);
        row("Level meters (L / R)", vm == 0 ? "LIVE" : vm == 1 ? "ANIMATED" : "OFF",
            "LIVE follows the real sound level (asks for audio permission). ANIMATED just moves while playing",
            new Runnable() { public void run() { Prefs.put(SettingsActivity.this, Prefs.VU_MODE, (vm + 1) % 3); build(); } });
        final int vs = Prefs.i(this, Prefs.VU_SENS, 1);
        row("Level meter sensitivity", vs == 0 ? "LOW" : vs == 2 ? "HIGH" : "NORMAL",
            "How big the swings are: LOW calmer, HIGH livelier (LIVE mode only)",
            new Runnable() { public void run() { Prefs.put(SettingsActivity.this, Prefs.VU_SENS, (vs + 1) % 3); build(); } });
        final boolean access = new MediaWatcher(this, null).hasAccess();
        row("Now playing bar", !b(Prefs.NOWPLAYING, true) ? "OFF" : access ? "ON" : "NO ACCESS",
            "Shows the song or station playing. Needs notification access for this launcher",
            new Runnable() { public void run() {
                boolean on = b(Prefs.NOWPLAYING, true);
                if (on && !access) { openSetting("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", null); return; }
                toggle(Prefs.NOWPLAYING, true);
            }});
    }

    private void buildSystem() {
        row("Default home app", isDefaultHome() ? "THIS APP" : "›",
            "Make Elgrand Top Menu Launcher the home screen (choose it and pick Always)",
            new Runnable() { public void run() { if (!openSetting(Settings.ACTION_HOME_SETTINGS, null)) openSetting(Settings.ACTION_SETTINGS, null); } });
        row("Display over other apps", overlayOk() ? "ALLOWED" : "NEEDED",
            "Needed for auto-start on Android 10 and later", new Runnable() { public void run() { requestOverlay(); } });
        row("Notification access", new MediaWatcher(this, null).hasAccess() ? "ALLOWED" : "NEEDED",
            "Lets the bottom bar show what's playing",
            new Runnable() { public void run() { openSetting("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", null); } });
        row("RECENT button helper", RecentsService.instance != null ? "ON" : "OFF",
            "Accessibility switch that lets RECENT open Android's own recents view, like a remote's recents key",
            new Runnable() { public void run() { try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) { } } });
        row("Usage access", "›", "Lets the built-in RECENT list show which apps you used recently",
            new Runnable() { public void run() { try { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); } catch (Exception ignored) { } } });
        row("Refresh app list", "›", "Re-reads installed apps and icons",
            new Runnable() { public void run() { Apps.invalidate(); Apps.load(SettingsActivity.this, new Apps.Done() { public void loaded(List<Apps.Entry> l) { hint.setText(l.size() + " apps found"); } }); } });
        row("Android settings", "›", "Opens the TV box's own settings",
            new Runnable() { public void run() { openSetting(Settings.ACTION_SETTINGS, null); } });
    }

    // ------------------------------------------------------------------ screensaver

    private void buildSaver() {
        String v = Prefs.s(this, SaverView.VIDEO, "");
        java.io.File f = new java.io.File(v);
        row("Video", v.length() == 0 ? "NONE  ›" : (f.isFile() ? f.getName() : "MISSING") + "  ›",
            v.length() == 0 ? "Choose a video from the box or a USB stick" : f.getPath(),
            new Runnable() { public void run() { open(SettingsActivity.this, P_PICK); } });
        final int m = Prefs.i(this, SaverView.MODE, SaverView.LOOP);
        row("Play", m == SaverView.ONCE ? "ONCE" : m == SaverView.FOLDER ? "FOLDER" : "LOOP",
            "LOOP the video  ·  ONCE, then the clock and weather on black  ·  FOLDER: every video in its folder in turn",
            new Runnable() { public void run() { Prefs.put(SettingsActivity.this, SaverView.MODE, (m + 1) % 3); build(); } });
        row("Show time and weather", onOff(b(SaverView.OVERLAY, true)),
            "The header with 映像, weather and the clock over the video", toggler(SaverView.OVERLAY, true));
        row("Test screensaver now", "›", "Plays it now - press any button to stop",
            new Runnable() { public void run() { startActivity(new Intent(SettingsActivity.this, SaverPreviewActivity.class)); } });
        row("Android screensaver setting", "›", "Choose \"Elgrand Top Menu Launcher\" as the screensaver and set when it starts",
            new Runnable() { public void run() {
                if (!openSetting(Settings.ACTION_DREAM_SETTINGS, null))
                    hint.setText("This box hides it - by ADB: settings put secure screensaver_components com.elgrand.menu/.ScreenSaver");
            }});
        if (focusIndex == 0) hint.setText("The video plays silently - whatever music is on keeps playing");
    }

    private void buildPick() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            if (!askedPerm) { askedPerm = true; requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, 7); }
            row("Allow access to videos", "›", "Needed to read videos on the box and USB sticks",
                new Runnable() { public void run() { requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, 7); } });
            return;
        }
        if (pickDir == null) {   // v5.4: choose INTERNAL or the SD card (or USB stick) first
            java.io.File in = android.os.Environment.getExternalStorageDirectory();
            row("INTERNAL", "›", "The box's own storage  ·  " + in.getPath(), openDir(in));
            java.util.List<java.io.File> ext = Storage.removable(this);
            if (ext.isEmpty())
                row("SD CARD", "NOT FOUND", "No SD card or USB stick can be read - check it is pushed fully in, then come back to this page", null);
            else for (java.io.File v : ext) {
                String n = Storage.name(this, v);
                row(ext.size() > 1 ? n + "  " + v.getName() : n, "›", v.getPath(), openDir(v));
            }
            if (focusIndex == 0) hint.setText("Where is the video?  INTERNAL or SD CARD");
            return;
        }
        final java.io.File up = pickDir.getParentFile();
        row("‹  Back", "", "Up one folder", new Runnable() { public void run() {
            pickDir = isRoot(pickDir) ? null : up; focusIndex = 0; build(); } });
        java.io.File[] fs = pickDir.listFiles();
        if (fs != null) {
            java.util.Arrays.sort(fs, new java.util.Comparator<java.io.File>() { public int compare(java.io.File a, java.io.File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName()); } });
            int n = 0;
            for (final java.io.File f : fs) {
                if (f.getName().startsWith(".")) continue;
                if (f.isDirectory()) { row(f.getName(), "›", f.getPath(), openDir(f)); n++; }
                else if (SaverView.isVideo(f.getName())) {
                    row(f.getName(), (f.length() / 1048576) + " MB", "Use this video for the screensaver", new Runnable() { public void run() {
                        Prefs.put(SettingsActivity.this, SaverView.VIDEO, f.getPath()); finish(); } });
                    n++;
                }
            }
            if (n == 0 && focusIndex == 0) hint.setText("No videos or folders here");
            else if (focusIndex == 0) hint.setText(pickDir.getPath());
        }
    }
    private boolean isRoot(java.io.File d) {
        String p = d.getPath();
        if (p.equals(android.os.Environment.getExternalStorageDirectory().getPath())) return true;
        for (java.io.File v : Storage.removable(this)) if (v.getPath().equals(p)) return true;
        return false;
    }
    private Runnable openDir(final java.io.File d) { return new Runnable() { public void run() { pickDir = d; focusIndex = 0; build(); } }; }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { if (code == 7) build(); }

    @Override public void onBackPressed() {   // in the video chooser, Back goes up a folder first
        if (P_PICK.equals(page) && pickDir != null) { pickDir = isRoot(pickDir) ? null : pickDir.getParentFile(); focusIndex = 0; build(); return; }
        super.onBackPressed();
    }

    private void buildAbout() {
        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        row("Elgrand Top Menu Launcher", "v" + ver, "Home screen for the E51 top screen", null);
        row("Font", "M+ 1p", "M+ FONTS, SIL Open Font License 1.1", null);
        row("Apps installed", Apps.cached() == null ? "…" : String.valueOf(Apps.cached().size()), "Including hidden apps", null);
    }

    // ------------------------------------------------------------------ actions

    private void pickTime(final String key, String title, int from, int to) {
        final java.util.List<Integer> v = new java.util.ArrayList<>();
        for (int m = from; m <= to; m += 30) v.add(m);
        String[] o = new String[v.size()];
        for (int i = 0; i < o.length; i++) o[i] = DayNight.hhmm(v.get(i));
        NDialog.choose(this, title, o, new NDialog.Choice() { public void chose(int w) {
            Prefs.put(SettingsActivity.this, key, v.get(w)); DayNight.reset(); build();
        }});
    }

    private void chooseInt(final String key, String title, final int[] vals, String unit) {
        String[] o = new String[vals.length];
        for (int i = 0; i < vals.length; i++) o[i] = vals[i] + unit;
        NDialog.choose(this, title, o, new NDialog.Choice() { public void chose(int w) { Prefs.put(SettingsActivity.this, key, vals[w]); build(); } });
    }

    private void autoMenu(final int idx) {
        final List<Prefs.Auto> l = Prefs.autos(this);
        if (idx >= l.size()) return;
        final Prefs.Auto a = l.get(idx);
        String name = Apps.label(this, a.cn);
        NDialog.choose(this, name == null ? "App" : name, new String[]{"Delay  (" + a.delay + " s)", "Move up", "Move down", "Remove"},
            new NDialog.Choice() { public void chose(int w) {
                if (w == 0) {
                    final int[] vals = {0, 2, 5, 8, 10, 15, 20, 25, 30, 45, 60, 90};
                    String[] o = new String[vals.length];
                    for (int i = 0; i < vals.length; i++) o[i] = vals[i] + " s";
                    NDialog.choose(SettingsActivity.this, "Open after", o, new NDialog.Choice() { public void chose(int k) {
                        a.delay = vals[k]; Prefs.setAutos(SettingsActivity.this, l); build();
                    }});
                    return;
                }
                if (w == 1 && idx > 0) { l.remove(idx); l.add(idx - 1, a); focusIndex = idx; }
                else if (w == 2 && idx < l.size() - 1) { l.remove(idx); l.add(idx + 1, a); focusIndex = idx + 2; }
                else if (w == 3) l.remove(idx);
                Prefs.setAutos(SettingsActivity.this, l); build();
            }});
    }

    private void slotMenu(final int i) {
        NDialog.choose(this, Slots.label(this, i), new String[]{"Choose app", "Rename button", "Show app list", "Reset to default"},
            new NDialog.Choice() { public void chose(int w) {
                if (w == 0) AppsActivity.pick(SettingsActivity.this, i);
                else if (w == 1) NDialog.input(SettingsActivity.this, "Rename", Slots.label(SettingsActivity.this, i), new NDialog.Text() {
                    public void entered(String s) {
                        if (s.length() == 0) Prefs.remove(SettingsActivity.this, "label" + i); else Prefs.put(SettingsActivity.this, "label" + i, s);
                        build();
                    }});
                else if (w == 2) { Slots.setApp(SettingsActivity.this, i, Slots.APPS); build(); }
                else { Slots.reset(SettingsActivity.this, i); build(); }
            }});
    }

    private boolean overlayOk() { return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this); }

    private void requestOverlay() {
        if (overlayOk()) { hint.setText("Already allowed"); return; }
        if (!openSetting(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())))
            if (!openSetting(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, null))
                hint.setText("This box has no screen for that permission — use Android settings › Apps › Special access");
    }

    private boolean isDefaultHome() {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        android.content.pm.ResolveInfo r = getPackageManager().resolveActivity(i, 0);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    private boolean openSetting(String action, Uri data) {
        try { startActivity(new Intent(action, data)); return true; } catch (Exception e) { return false; }
    }
}
