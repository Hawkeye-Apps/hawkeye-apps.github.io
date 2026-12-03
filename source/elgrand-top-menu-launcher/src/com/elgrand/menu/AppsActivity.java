package com.elgrand.menu;

import android.app.Activity;
import android.content.*;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.util.List;
import java.util.Set;

/** All apps as big Nissan buttons. Also used to choose an app for a home button or for auto-start. */
public class AppsActivity extends Activity {
    static final String EXTRA_SLOT = "slot", EXTRA_AUTO = "auto";
    private int slot = -1;
    private boolean pickAuto, showHidden;
    private PagedGrid grid;
    private String hintBase = "";
    private InfoBar hint;
    private HeaderView header;

    static void pick(Activity a, int slot) { a.startActivity(new Intent(a, AppsActivity.class).putExtra(EXTRA_SLOT, slot)); }
    static void pickAuto(Activity a) { a.startActivity(new Intent(a, AppsActivity.class).putExtra(EXTRA_AUTO, true)); }
    boolean picking() { return slot >= 0 || pickAuto; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        slot = getIntent().getIntExtra(EXTRA_SLOT, -1);
        pickAuto = getIntent().getBooleanExtra(EXTRA_AUTO, false);
        float u = Style.u(this);
        int mx = (int) (getResources().getDisplayMetrics().widthPixels * 0.055f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Style.bg(this));
        root.setPadding(mx, 0, mx, (int) (16 * u));   // bar body ends 20u above the bottom (E51 spec)

        header = new HeaderView(this, "APPS", false);
        // v5.6: the settings cog moved to the home screen's yellow bar
        root.addView(header, new LinearLayout.LayoutParams(-1, (int) (Style.HEADER_H * u)));

        grid = new PagedGrid(this);   // 2 x 3 per page, swipe up / down (spec section 4)
        grid.listener = new PagedGrid.PageListener() { public void page(int i, int n) { showHint(); } };
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));

        hint = new InfoBar(this, false);
        hint.setText("Loading apps…");
        hint.setBack(new View.OnClickListener() { public void onClick(View v) { onBackPressed(); } });
        if (!picking()) {
            hint.setAction("HIDDEN").setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                showHidden = !showHidden; fill(Apps.cached());
            }});
            hint.setAction2("RECENT").setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                RecentActivity.open(AppsActivity.this);
            }});
            hint.action2.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
                startActivity(new Intent(AppsActivity.this, RecentActivity.class));   // always the built-in list
                return true;
            }});
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int) ((Style.BAR_H + 4) * u));
        lp.topMargin = (int) (19 * u);
        root.addView(hint, lp);
        setContentView(root);
    }

    private void setHint(String s) { hintBase = s; showHint(); }
    private void showHint() {
        int n = grid.pages();
        hint.setText(n > 1 ? (grid.page() + 1) + "/" + n + " · " + hintBase : hintBase);   // page first so it never gets cut off
        hint.setStorage(!picking() && !showHidden ? Storage.read(this) : null);              // free space, internal and USB / SD
    }

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { Apps.invalidate(); load(); }
    };

    private void load() { Apps.load(this, new Apps.Done() { public void loaded(List<Apps.Entry> list) { fill(list); } }); }

    @Override protected void onResume() {
        super.onResume(); Style.immersive(this);
        IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_REMOVED); f.addAction(Intent.ACTION_PACKAGE_ADDED); f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);
        load();
    }
    @Override protected void onPause() { try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) { } super.onPause(); }

    private void fill(List<Apps.Entry> list) {
        if (list == null) { load(); return; }
        int keep = -1;
        View f = getCurrentFocus();
        if (f != null && f.getParent() == grid) keep = grid.indexOfChild(f);
        grid.removeAllViews();
        Set<String> hidden = Prefs.hidden(this);

        if (slot >= 0) header.title = Slots.label(this, slot);
        else if (pickAuto) header.title = "AUTO-START";
        else header.title = showHidden ? "HIDDEN APPS" : "APPS";
        // English then Japanese, as on the E51's own screens
        header.jp = (slot < 0 && !pickAuto) ? (showHidden ? "非表示アプリ" : "アプリ") : null;
        hint.setJp(header.jp);   // v4.8: the screen's Japanese starts the yellow bar
        header.invalidate();

        if (slot >= 0) {
            NButton d = new NButton(this).label("APP LIST").icon(Style.pixel3d(this, R.drawable.ic3_apps));
            d.textFrac = 0.36f;
            d.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Slots.setApp(AppsActivity.this, slot, Slots.APPS); finish();
            }});
            grid.addView(d);
        }
        int count = 0, hiddenCount = 0;
        for (final Apps.Entry e : list) {
            boolean h = hidden.contains(e.cn.flattenToString());
            if (h) hiddenCount++;
            if (!picking() && h != showHidden) continue;   // pickers show every app, hidden or not
            count++;
            NButton n = new NButton(this).label(e.label).icon(e.icon);
            n.textFrac = 0.36f; n.iconFrac = 0.66f;
            n.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (slot >= 0) { Slots.setApp(AppsActivity.this, slot, e.cn.flattenToString()); finish(); }
                else if (pickAuto) { Prefs.addAuto(AppsActivity.this, e.cn); finish(); }
                else Apps.launch(AppsActivity.this, e.cn);
            }});
            if (!picking()) n.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { appMenu(e); return true; } });
            grid.addView(n);
        }

        if (slot >= 0) setHint("Choose the app for this button");
        else if (pickAuto) setHint("Choose an app to open automatically");
        else if (showHidden) setHint(count == 0 ? "No hidden apps" : "Long-press an app to unhide it");
        else setHint(count + " apps");
        if (hint.action != null) hint.action.label(showHidden ? "DONE" : hiddenCount > 0 ? "HIDDEN " + hiddenCount : "HIDDEN");

        if (grid.getChildCount() > 0) grid.getChildAt(Math.max(0, Math.min(keep, grid.getChildCount() - 1))).requestFocus();
        else if (hint.action != null) hint.action.requestFocus();
    }

    private void appMenu(final Apps.Entry e) {
        final String pkg = e.cn.getPackageName();
        final boolean h = Prefs.isHidden(this, e.cn);
        final boolean sys = Apps.isSystem(this, pkg);
        final java.util.List<String> opts = new java.util.ArrayList<>();
        opts.add("Open");
        opts.add(h ? "Unhide" : "Hide");
        opts.add("Put on a home button");
        opts.add("Add to auto-start");
        opts.add("App info");
        if (!sys) opts.add("Uninstall");
        NDialog.choose(this, e.label, opts.toArray(new String[0]), new NDialog.Choice() {
            public void chose(int w) {
                String o = opts.get(w);
                if (o.equals("Open")) Apps.launch(AppsActivity.this, e.cn);
                else if (o.equals("Hide")) {
                    Prefs.setHidden(AppsActivity.this, e.cn, true); fill(Apps.cached());
                    Toast.makeText(AppsActivity.this, e.label + " hidden — HIDDEN APPS to bring it back", Toast.LENGTH_SHORT).show();
                } else if (o.equals("Unhide")) { Prefs.setHidden(AppsActivity.this, e.cn, false); fill(Apps.cached()); }
                else if (o.equals("Put on a home button")) {
                    String[] names = new String[Slots.N];
                    for (int i = 0; i < Slots.N; i++) names[i] = Slots.label(AppsActivity.this, i);
                    NDialog.choose(AppsActivity.this, "Which button?", names, new NDialog.Choice() {
                        public void chose(int i) { Slots.setApp(AppsActivity.this, i, e.cn.flattenToString()); }
                    });
                } else if (o.equals("Add to auto-start")) {
                    Prefs.addAuto(AppsActivity.this, e.cn);
                    Toast.makeText(AppsActivity.this, e.label + " added to auto-start", Toast.LENGTH_SHORT).show();
                } else if (o.equals("App info")) Apps.info(AppsActivity.this, pkg);
                else if (o.equals("Uninstall")) Apps.uninstall(AppsActivity.this, pkg);
            }
        });
    }

    @Override public void onBackPressed() { if (showHidden) { showHidden = false; fill(Apps.cached()); } else super.onBackPressed(); }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) Style.immersive(this); }
}
