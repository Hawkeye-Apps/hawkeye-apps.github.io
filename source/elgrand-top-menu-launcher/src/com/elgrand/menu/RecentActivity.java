package com.elgrand.menu;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.util.*;

/** RECENT 最近: apps used recently, in the 2 x 3 Apps layout. Tap to open, CLOSE ALL to clear them.
 *  Used when Android's own recents view can't be opened (or by choice). */
public class RecentActivity extends Activity {
    private PagedGrid grid;
    private InfoBar bar;
    private HeaderView header;
    private NButton closeAll, sysBtn;

    static void open(Activity a) {
        // Prefer Android's own recents view, exactly like the remote's recents key
        if (RecentsService.showRecents()) return;
        a.startActivity(new Intent(a, RecentActivity.class));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        float u = Style.u(this);
        int mx = (int) (getResources().getDisplayMetrics().widthPixels * 0.055f);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Style.bg(this));
        root.setPadding(mx, 0, mx, (int) (16 * u));
        header = new HeaderView(this, "RECENT", false);
        header.jp = "最近";
        root.addView(header, new LinearLayout.LayoutParams(-1, (int) (Style.HEADER_H * u)));
        grid = new PagedGrid(this);   // 2 x 3 per page, swipe up / down (spec section 4)
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));
        bar = new InfoBar(this, false);
        closeAll = bar.setAction("CLOSE ALL");
        sysBtn = bar.setAction2("ANDROID");
        closeAll.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeAll(); } });
        sysBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { system(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int) ((Style.BAR_H + 4) * u));
        lp.topMargin = (int) (19 * u);
        root.addView(bar, lp);
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume(); Style.immersive(this);
        Apps.load(this, new Apps.Done() { public void loaded(List<Apps.Entry> l) { fill(); } });
    }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) Style.immersive(this); }

    // ------------------------------------------------------------------ data

    private boolean usageAccess() {
        try {
            AppOpsManager ops = (AppOpsManager) getSystemService(APP_OPS_SERVICE);
            int m = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), getPackageName());
            return m == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) { return false; }
    }

    /** Recently used launchable apps, newest first, minus any cleared since they were last used. */
    private List<Apps.Entry> recent() {
        List<Apps.Entry> out = new ArrayList<>();
        List<Apps.Entry> all = Apps.cached();
        if (all == null) return out;
        final Map<String, Long> last = new HashMap<>();
        try {
            UsageStatsManager um = (UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            List<UsageStats> st = um.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 3 * 24 * 3600_000L, now);
            if (st != null) for (UsageStats s : st) {
                if (s.getLastTimeUsed() <= 0 || s.getTotalTimeInForeground() <= 0) continue;
                Long o = last.get(s.getPackageName());
                if (o == null || s.getLastTimeUsed() > o) last.put(s.getPackageName(), s.getLastTimeUsed());
            }
        } catch (Throwable ignored) { }
        android.content.SharedPreferences sp = Prefs.sp(this);
        Set<String> seen = new HashSet<>();
        for (Apps.Entry e : all) {
            String p = e.cn.getPackageName();
            Long t = last.get(p);
            if (t == null || seen.contains(p)) continue;
            if (t <= sp.getLong("closed_" + p, 0)) continue;    // cleared since it was last used
            seen.add(p); out.add(e);
        }
        Collections.sort(out, new Comparator<Apps.Entry>() { public int compare(Apps.Entry a, Apps.Entry b) {
            return Long.compare(last.get(b.cn.getPackageName()), last.get(a.cn.getPackageName()));
        }});
        return out;
    }

    private List<Apps.Entry> shown = new ArrayList<>();

    private void fill() {
        grid.removeAllViews();
        sysBtn.label(RecentsService.instance != null ? "ANDROID" : "ANDROID…");
        if (!usageAccess()) {
            shown = new ArrayList<>();
            NButton b = new NButton(this).label("ALLOW USAGE ACCESS"); b.textFrac = 0.3f;
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openSetting(Settings.ACTION_USAGE_ACCESS_SETTINGS); } });
            grid.addView(b);
            bar.setText("To list recent apps, allow usage access for Elgrand Top Menu Launcher");
            b.requestFocus();
            return;
        }
        shown = recent();
        for (final Apps.Entry e : shown) {
            NButton n = new NButton(this).label(e.label).icon(e.icon);
            n.textFrac = 0.36f; n.iconFrac = 0.66f;
            n.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { Apps.launch(RecentActivity.this, e.cn); } });
            n.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { appMenu(e); return true; } });
            grid.addView(n);
        }
        bar.setText(shown.isEmpty() ? "No recent apps" : shown.size() + " recent  ·  long-press to close");
        if (grid.getChildCount() > 0) grid.getChildAt(0).requestFocus(); else closeAll.requestFocus();
    }

    // ------------------------------------------------------------------ actions

    /** Stops the app's background processes and drops it from this list. */
    private void close(Apps.Entry e) {
        String p = e.cn.getPackageName();
        try { ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).killBackgroundProcesses(p); } catch (Throwable ignored) { }
        Prefs.sp(this).edit().putLong("closed_" + p, System.currentTimeMillis()).apply();
    }

    private void closeAll() {
        if (shown.isEmpty()) { bar.setText("Nothing to close"); return; }
        int n = shown.size();
        for (Apps.Entry e : new ArrayList<>(shown)) close(e);
        fill();
        bar.setText(n + " app" + (n == 1 ? "" : "s") + " closed");
    }

    private void appMenu(final Apps.Entry e) {
        NDialog.choose(this, e.label, new String[]{"Open", "Close", "Force stop (App info)"}, new NDialog.Choice() {
            public void chose(int w) {
                if (w == 0) Apps.launch(RecentActivity.this, e.cn);
                else if (w == 1) { close(e); fill(); bar.setText(e.label + " closed"); }
                else Apps.info(RecentActivity.this, e.cn.getPackageName());
            }
        });
    }

    /** Android's own recents view; if the helper isn't switched on, take the user to switch it on. */
    private void system() {
        if (RecentsService.showRecents()) return;
        if (RecentsService.instance != null) { bar.setText("This box has no Android recents view — use this screen instead"); return; }
        Toast.makeText(this, "Turn on 'Elgrand Top Menu Launcher' in Accessibility, then RECENT opens Android recents", Toast.LENGTH_LONG).show();
        openSetting(Settings.ACTION_ACCESSIBILITY_SETTINGS);
    }

    private void openSetting(String a) {
        try { startActivity(new Intent(a)); } catch (Exception ex) {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) { }
        }
    }
}
