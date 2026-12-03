package com.elgrand.menu;

import android.app.Activity;
import android.content.*;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import java.util.List;

public class MainActivity extends Activity implements MediaWatcher.Ui {
    private HeaderView header;
    private final NButton[] btn = new NButton[Slots.N];
    private InfoBar bar;
    private MediaWatcher media;
    private int lastSlot = 0;

    /** Lays the screen out on the 1280x720 design grid, stretched to the real screen. */
    class HomeLayout extends ViewGroup {
        HomeLayout(Context c) { super(c); }
        @Override protected void onMeasure(int ws, int hs) {
            setMeasuredDimension(MeasureSpec.getSize(ws), MeasureSpec.getSize(hs));
            int W = getMeasuredWidth(), H = getMeasuredHeight();
            for (int i = 0; i < getChildCount(); i++) {
                int[] r = rect(i, W, H);
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(r[2] - r[0], MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(r[3] - r[1], MeasureSpec.EXACTLY));
            }
        }
        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
            for (int i = 0; i < getChildCount(); i++) {
                int[] q = rect(i, r - l, b - t);
                getChildAt(i).layout(q[0], q[1], q[2], q[3]);
            }
            sameTextSize();
        }
        /** child 0 = header, 1..6 = buttons (column by column), 7 = bottom bar */
        int[] rect(int i, int W, int H) {
            float v = H / 720f, u = Style.u(getContext());
            float mx = W * 0.055f;
            if (i == 0) return new int[]{0, 0, W, (int) (Style.HEADER_H * v)};
            if (i == 7) return new int[]{(int) mx, (int) (Style.BAR_TOP * v), (int) (W - mx + 3 * u), (int) ((Style.BAR_TOP + Style.BAR_H) * v + 4 * u)};
            int k = i - 1, col = k / 3, row = k % 3;
            float gy0 = Style.GRID_TOP * v, gy1 = Style.GRID_BOT * v, cg = 30 * u, rg = Style.ROW_GAP * v;   // E51 spec grid
            float cw = (W - 2 * mx - cg) / 2, rh = (gy1 - gy0 - 2 * rg) / 3;
            float x = mx + col * (cw + cg), y = gy0 + row * (rh + rg);
            return new int[]{(int) x, (int) y, (int) (x + cw + 3 * u), (int) (y + rh + 5 * u)};
        }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        HomeLayout root = new HomeLayout(this);
        root.setBackground(Style.bg(this));

        header = new HeaderView(this, Prefs.s(this, Prefs.TITLE, "MEDIA"), true);   // home screen: clock shown
        int mx = (int) (getResources().getDisplayMetrics().widthPixels * 0.055f);
        header.setPadding(mx, 0, mx, 0);
        header.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { openSettings(); return true; } });
        root.addView(header);

        for (int i = 0; i < Slots.N; i++) {
            final int slot = i;
            btn[i] = new NButton(this).icon(Style.pixel3d(this, Slots.ICON[i]));
            btn[i].setOnClickListener(new View.OnClickListener() { public void onClick(View v) { lastSlot = slot; Slots.open(MainActivity.this, slot); } });
            btn[i].setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { slotMenu(slot); return true; } });
            root.addView(btn[i]);
        }

        bar = new InfoBar(this, true);
        Weather.home = new Weather.Listener() { public void changed() { showDay(); } };
        bar.saver.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {   // v5.8: screensaver now
            startActivity(new Intent(MainActivity.this, SaverPreviewActivity.class));
        }});
        bar.music.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {   // v4.8: one button to the Media screen
            startActivity(new android.content.Intent(MainActivity.this, NowPlayingActivity.class));
        }});
        bar.cog.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openSettings(); } });
        bar.wifi.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openWifi(); } });
        View.OnClickListener toWeather = new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(MainActivity.this, WeatherActivity.class)); } };
        bar.text.setOnClickListener(toWeather);   // v5.5: the bar shows the date and weather; tap = Weather page
        bar.setOnClickListener(toWeather);
        root.addView(bar);

        // D-pad wiring: bottom row of buttons drops into the bar, and back up again.
        for (int i = 0; i < Slots.N; i++) btn[i].setId(View.generateViewId());
        bar.text.setId(View.generateViewId()); bar.saver.setId(View.generateViewId()); bar.music.setId(View.generateViewId()); bar.wifi.setId(View.generateViewId()); bar.cog.setId(View.generateViewId());
        btn[2].setNextFocusDownId(bar.text.getId());
        btn[5].setNextFocusDownId(bar.cog.getId());
        bar.cog.setNextFocusUpId(btn[5].getId());
        bar.text.setNextFocusUpId(btn[2].getId());
        bar.music.setNextFocusUpId(btn[5].getId()); bar.wifi.setNextFocusUpId(btn[5].getId());

        setContentView(root);
        media = new MediaWatcher(this, this);
        android.content.IntentFilter df = new android.content.IntentFilter(Intent.ACTION_DATE_CHANGED);
        df.addAction(Intent.ACTION_TIME_CHANGED); df.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(dayReceiver, df);   // the date in the bar changes at midnight
        AutoStart.onBoot(this);   // first start after power-on (in case the boot broadcast is late or blocked)

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED); f.addAction(Intent.ACTION_PACKAGE_REMOVED); f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);
    }

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { Apps.invalidate(); loadApps(); }
    };

    private void loadApps() {
        Apps.load(this, new Apps.Done() { public void loaded(List<Apps.Entry> list) {
            Slots.autoAssign(MainActivity.this, list);
            refresh();
        }});
    }

    /** All six buttons use one text size: the largest at which every label fits, as on the Nissan menus. */
    private void sameTextSize() {
        float min = Float.MAX_VALUE;
        for (NButton b : btn) if (b.getWidth() > 0) min = Math.min(min, b.fitSize(b.getWidth(), b.getHeight()));
        if (min == Float.MAX_VALUE) return;
        for (NButton b : btn) { if (b.forceTs != min) { b.forceTs = min; b.invalidate(); } }
        Style.homeTs = min;
        Prefs.sp(this).edit().putFloat("home_ts", min).apply();
    }

    private void refresh() {
        if ("TV".equals(Prefs.s(this, Prefs.TITLE, null))) Prefs.remove(this, Prefs.TITLE);   // v5.6: old default TV -> MEDIA
        header.title = Prefs.s(this, Prefs.TITLE, "MEDIA");
        header.jp = "MEDIA".equals(header.title) ? "メディア" : "TV".equals(header.title) ? "テレビ" : null;   // Japanese only alongside a default title
        header.invalidate();
        bar.setJp(header.jp);   // v4.8: the same Japanese starts the yellow bar
        for (int i = 0; i < Slots.N; i++) btn[i].label(Slots.label(this, i));
        sameTextSize();
    }

    @Override protected void onResume() {
        super.onResume();
        dayKey = null; showDay();
        Weather.refresh(this, false);
        Style.immersive(this);
        refresh();
        loadApps();
        media.stop(); media.start();
        IntentFilter nf = new IntentFilter("android.net.conn.CONNECTIVITY_CHANGE");
        nf.addAction("android.net.wifi.STATE_CHANGE"); nf.addAction("android.net.wifi.WIFI_STATE_CHANGED");
        registerReceiver(netReceiver, nf);
        updateWifi();
        btn[lastSlot].requestFocus();
    }

    @Override protected void onPause() {
        media.stop();
        try { unregisterReceiver(netReceiver); } catch (Exception ignored) { }
        super.onPause();
    }

    // ---------- Wi-Fi button: orange when connected, grey and crossed out when not ----------
    private final BroadcastReceiver netReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { updateWifi(); }
    };
    private Boolean wifiShown;

    @SuppressWarnings("deprecation")
    private boolean wifiConnected() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                for (android.net.Network n : cm.getAllNetworks()) {
                    android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                    if (nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return true;
                }
                return false;
            }
            android.net.NetworkInfo ni = cm.getNetworkInfo(android.net.ConnectivityManager.TYPE_WIFI);
            return ni != null && ni.isConnected();
        } catch (Exception e) { return false; }
    }

    private void updateWifi() {
        boolean on = wifiConnected();
        if (wifiShown != null && wifiShown == on) return;
        wifiShown = on;
        bar.wifi.fixedTint = on ? 0 : 0xFF6E6E72;   // connected: day/night glyph colour; not connected: dim grey, crossed out
        bar.wifi.icon(Style.pixel(this, on ? R.drawable.ic_wifi_on : R.drawable.ic_wifi_off));
    }

    private void openWifi() {
        String[] acts = {android.provider.Settings.ACTION_WIFI_SETTINGS, android.provider.Settings.ACTION_WIRELESS_SETTINGS, android.provider.Settings.ACTION_SETTINGS};
        for (String a : acts) {
            try { startActivity(new Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (Exception ignored) { }
        }
    }
    @Override protected void onDestroy() { try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) { } try { unregisterReceiver(dayReceiver); } catch (Exception ignored) { } super.onDestroy(); }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) Style.immersive(this); }
    @Override public void onBackPressed() { /* home screen: nothing behind it */ }

    // v5.5: the bar always shows the date and weather (the music note button leads to the Media screen)
    @Override public void nowPlaying(String text, boolean playing) { }
    @Override public void idle(String hint) { }

    private String dayKey;
    private final java.text.SimpleDateFormat dayFmt = new java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.UK);
    private final android.content.BroadcastReceiver dayReceiver = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) { showDay(); }
    };

    /** "Wed 4 Nov  ·  [icon] 12°  Partly cloudy" - built only when the date or the forecast changes. */
    private void showDay() {
        Weather.Data d = Weather.data(this);
        String date = dayFmt.format(new java.util.Date());
        String key = date + '|' + (d == null ? "" : d.temp + d.icon + d.cond);
        if (key.equals(dayKey)) return;
        dayKey = key;
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(date).append("  ·  ");
        if (d == null) sb.append("Weather loading…");
        else {
            int at = sb.length(); sb.append("\u00A0");
            sb.setSpan(new IconSpan(Style.pixel3d(this, WeatherActivity.res(d.icon))), at, at + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            String c = d.cond.length() > 1 ? d.cond.charAt(0) + d.cond.substring(1).toLowerCase(java.util.Locale.UK) : d.cond;
            sb.append(" ").append(d.temp);
            final CharSequence shortText = new android.text.SpannableStringBuilder(sb);   // without the conditions
            sb.append("  ").append(c);
            bar.setText(sb);
            // v5.8: with four bar buttons, long conditions ("Partly cloudy") may not fit - then show date, icon and temperature only
            bar.text.post(new Runnable() { public void run() {
                android.text.Layout l = bar.text.getLayout();
                if (l != null && l.getLineCount() > 0 && l.getEllipsisCount(0) > 0) bar.setText(shortText);
            }});
            return;
        }
        bar.setText(sb);
    }

    /** Weather pixel icon inside the bar text, 1.4 x the text size, centred on the line, blocky. */
    static final class IconSpan extends android.text.style.ReplacementSpan {
        private final android.graphics.Bitmap b; private final android.graphics.Paint ip = new android.graphics.Paint();
        private final android.graphics.Rect dst = new android.graphics.Rect();
        IconSpan(android.graphics.Bitmap b) { this.b = b; ip.setFilterBitmap(false); }
        @Override public int getSize(android.graphics.Paint p, CharSequence t, int s, int e, android.graphics.Paint.FontMetricsInt fm) {
            return (int) (p.getTextSize() * 1.45f);
        }
        @Override public void draw(android.graphics.Canvas c, CharSequence t, int s, int e, float x, int top, int y, int bottom, android.graphics.Paint p) {
            int sz = (int) (p.getTextSize() * 1.4f), cy = (top + bottom) / 2;
            dst.set((int) x, cy - sz / 2, (int) x + sz, cy + sz / 2);
            if (b != null) c.drawBitmap(b, null, dst, ip);
        }
    }

    private void openSettings() { startActivity(new Intent(this, SettingsActivity.class)); }

    private void slotMenu(final int i) {
        NDialog.choose(this, Slots.label(this, i), new String[]{
                "Choose app  (" + Slots.describe(this, i) + ")", "Rename button", "Show app list", "Reset to default"
        }, new NDialog.Choice() { public void chose(int w) {
            if (w == 0) AppsActivity.pick(MainActivity.this, i);
            else if (w == 1) NDialog.input(MainActivity.this, "Rename", Slots.label(MainActivity.this, i), new NDialog.Text() {
                public void entered(String s) {
                    if (s.length() == 0) Prefs.remove(MainActivity.this, "label" + i); else Prefs.put(MainActivity.this, "label" + i, s);
                    refresh();
                }});
            else if (w == 2) { Slots.setApp(MainActivity.this, i, Slots.APPS); refresh(); }
            else { Slots.reset(MainActivity.this, i); loadApps(); refresh(); }
        }});
    }
}
