package com.elgrand.menu;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.TextPaint;
import android.view.View;
import android.widget.LinearLayout;

/** Weather page (tap the temperature on the home bar): now, the next hours, a warning or outlook line and 6 days.
 *  Everything is drawn by one view from strings prepared when the forecast arrives, so drawing does no work. */
public class WeatherActivity extends Activity {
    private Board board;
    private InfoBar bar;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        float u = Style.u(this);
        int mx = (int) (getResources().getDisplayMetrics().widthPixels * 0.055f);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Style.bg(this));
        root.setPadding(mx, 0, mx, (int) (16 * u));
        HeaderView header = new HeaderView(this, "WEATHER", false);
        header.jp = "天気";
        root.addView(header, new LinearLayout.LayoutParams(-1, (int) (Style.HEADER_H * u)));
        board = new Board(this);
        root.addView(board, new LinearLayout.LayoutParams(-1, 0, 1f));
        bar = new InfoBar(this, false);   // ends with the back button
        bar.setJp("天気");
        bar.setAction("LOCATION").setOnClickListener(new View.OnClickListener() { public void onClick(View v) { askTown(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int) ((Style.BAR_H + 4) * u));
        lp.topMargin = (int) (19 * u);
        root.addView(bar, lp);
        setContentView(root);
        if (bar.back != null) bar.back.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume(); Style.immersive(this);
        Weather.page = new Weather.Listener() { public void changed() { show(); } };
        show();
        Weather.refresh(this, false);   // at most every 30 min; the last forecast shows straight away
    }
    @Override protected void onPause() { Weather.page = null; super.onPause(); }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) Style.immersive(this); }

    private void show() {
        Weather.Data d = Weather.data(this);
        board.set(d);
        if (!DayNight.located(this)) bar.setText(d == null ? "Loading weather…  ·  set your town with LOCATION" : "Middle of England  ·  set your town with LOCATION");
        else if (d == null) bar.setText("Loading weather…");
        else bar.setText(d.place.length() > 0 ? d.place + "  ·  updated " + d.updated : "Updated " + d.updated);
    }

    /** LOCATION: type a town, pick it from the matches. Sets the weather, Met Office warnings (UK) and sunrise / sunset. */
    private void askTown() {
        NDialog.input(this, "Your town", Prefs.s(this, "wx_place", ""), new NDialog.Text() { public void entered(final String q) {
            if (q.length() < 2) return;
            bar.setText("Searching for " + q + "…");
            new Thread(new Runnable() { public void run() {
                java.util.List<Weather.Place> r = null;
                try { r = Weather.search(q); } catch (Throwable ignored) { }
                final java.util.List<Weather.Place> res = r;
                runOnUiThread(new Runnable() { public void run() {
                    if (isFinishing()) return;
                    if (res == null) { bar.setText("No internet - try again later"); return; }
                    final int n = res.size();
                    String[] o = new String[n + 1];
                    for (int i = 0; i < n; i++) o[i] = res.get(i).label;
                    o[n] = "Use the default (middle of England)";
                    if (n == 0) bar.setText("Nothing found for " + q);
                    NDialog.choose(WeatherActivity.this, n == 0 ? "Nothing found" : "Which one?", o, new NDialog.Choice() { public void chose(int w) {
                        Weather.setPlace(WeatherActivity.this, w < n ? res.get(w) : null);
                        show();
                    }});
                }});
            }}).start();
        }});
    }

    /** Pixel icon for a Weather.icon() name. */
    static int res(String n) {
        switch (n) {
            case "sun": return R.drawable.wx_sun;
            case "moon": return R.drawable.wx_moon;
            case "partly": return R.drawable.wx_partly;
            case "rain": return R.drawable.wx_rain;
            case "showers": return R.drawable.wx_showers;
            case "fog": return R.drawable.wx_fog;
            case "snow": return R.drawable.wx_snow;
            case "thunder": return R.drawable.wx_thunder;
            case "warn": return R.drawable.wx_warn;
            case "trend": return R.drawable.wx_trend;
            case "trend_up": return R.drawable.wx_trend_up;
            case "trend_flat": return R.drawable.wx_trend_flat;
            default: return R.drawable.wx_cloud;
        }
    }

    static final class Board extends View {
        private Weather.Data d;
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG), ip = new Paint(), lp = new Paint();
        private final TextPaint sp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Rect dst = new Rect();
        private final Typeface med, reg;
        private String strip = "";   // warning / outlook, ellipsized to fit
        private final float[] dx = new float[Weather.DAYS], nameW = new float[Weather.DAYS], jpW = new float[Weather.DAYS], hiW = new float[Weather.DAYS], loW = new float[Weather.DAYS];
        private float nowTs = 150;   // current-temperature size, shrunk in prepare() so it never runs under the icon
        private static final int[] WHITE = {0xFFFFFFFF, 0xFFDEDEDA};
        private float u, dw;

        Board(Context c) {
            super(c);
            med = Style.fontMed(c); reg = Style.font(c);
            Style.smooth(tp); Style.smooth(sp);
            ip.setFilterBitmap(false);   // pixel icons stay blocky
            lp.setColor(0xFF28282C); lp.setStrokeWidth(1);
        }

        void set(Weather.Data data) { d = data; prepare(); invalidate(); }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { prepare(); }

        /** Work that depends on the data or the size, done once (not per frame). */
        private void prepare() {
            u = Style.u(this);
            float bw = getWidth();
            dw = (bw - 14 * u * (Weather.DAYS - 1)) / Weather.DAYS;
            for (int i = 0; i < Weather.DAYS; i++) dx[i] = i * (dw + 14 * u);
            if (d == null || bw <= 0) { strip = ""; return; }
            // measurements done once per forecast, not per frame
            tp.setLetterSpacing(0); tp.setTypeface(med);
            nowTs = 150; tp.setTextSize(nowTs * u);
            while (nowTs > 60 && tp.measureText(d.temp) > (244 - 10 - 22) * u) { nowTs -= 4; tp.setTextSize(nowTs * u); }
            for (int i = 0; i < d.days; i++) {
                tp.setTypeface(reg); tp.setTextSize(30 * u); tp.setLetterSpacing(0.04f); nameW[i] = tp.measureText(d.dName[i]);
                tp.setTypeface(med); tp.setLetterSpacing(0); jpW[i] = Style.jp(null, d.dJp[i], 0, 0, tp);
                tp.setTextSize(38 * u); hiW[i] = tp.measureText(d.dHi[i]);
                tp.setTextSize(34 * u); loW[i] = tp.measureText(d.dLo[i]);
            }
            boolean warn = d.warning.length() > 0;
            sp.setTypeface(med); sp.setTextSize(32 * u);
            String s = warn ? d.warning : d.trend;
            strip = TextUtils.ellipsize(s, sp, bw - 392 * u - 92 * u - 20 * u, TextUtils.TruncateAt.END).toString();
        }

        private void icon(Canvas c, String name, float x, float y, float s) {
            Bitmap b = Style.pixel3d(getContext(), res(name));   // decoded once, cached
            dst.set((int) x, (int) y, (int) (x + s), (int) (y + s));
            c.drawBitmap(b, null, dst, ip);
        }

        /** Day/night gradient text, button shadow, optionally 15% taller (labels). Returns the width. */
        private float txt(Canvas c, String s, float x, float cy, float size, Typeface f, boolean tall, int align, boolean head) {
            tp.setTypeface(f); tp.setTextSize(size * u);
            tp.setLetterSpacing(tall ? 0.04f : 0);
            if (head) Style.headerShadow(tp, u); else tp.setShadowLayer(1.2f * u, 1.5f * u, 1.5f * u, 0xE0000000);
            Style.buttonText(tp, cy, getContext());
            float w = tp.measureText(s), x0 = align == 0 ? x : align == 1 ? x - w / 2 : x - w;
            Paint.FontMetrics fm = tp.getFontMetrics(); float base = cy - (fm.ascent + fm.descent) / 2;
            if (tall) { c.save(); c.scale(1, NButton.TALL, 0, cy); }
            c.drawText(s, x0, base, tp);
            if (tall) c.restore();
            tp.setShader(null); tp.clearShadowLayer();
            return w;
        }

        /** White text (temperatures), optionally bolder and squeezed sideways (k < 1) about its anchor. */
        private void white(Canvas c, String s, float x, float cy, float size, int align, boolean head, float stroke) {
            tp.setTypeface(med); tp.setTextSize(size * u); tp.setLetterSpacing(0);
            tp.setStyle(stroke > 0 ? Paint.Style.FILL_AND_STROKE : Paint.Style.FILL); tp.setStrokeWidth(stroke * u);
            if (head) Style.headerShadow(tp, u); else tp.setShadowLayer(1.2f * u, 1.5f * u, 1.5f * u, 0xE0000000);
            float h = size * u * 0.42f; tp.setShader(Style.vshader(cy - h, cy + h, WHITE, null));
            float w = tp.measureText(s), x0 = align == 0 ? x : x - w / 2;
            Paint.FontMetrics fm = tp.getFontMetrics();
            c.drawText(s, x0, cy - (fm.ascent + fm.descent) / 2, tp);
            tp.setShader(null); tp.clearShadowLayer(); tp.setStyle(Paint.Style.FILL); tp.setStrokeWidth(0);
        }

        /** Flat-colour text (selected plates, small labels). */
        private float flat(Canvas c, String s, float x, float cy, float size, Typeface f, int col, boolean tall, int align, float stroke) {
            tp.setTypeface(f); tp.setTextSize(size * u); tp.setLetterSpacing(tall ? 0.04f : 0); tp.setColor(col); tp.setShader(null);
            tp.setStyle(stroke > 0 ? Paint.Style.FILL_AND_STROKE : Paint.Style.FILL); tp.setStrokeWidth(stroke * u);
            float w = tp.measureText(s), x0 = align == 0 ? x : align == 1 ? x - w / 2 : x - w;
            Paint.FontMetrics fm = tp.getFontMetrics(); float base = cy - (fm.ascent + fm.descent) / 2;
            if (tall) { c.save(); c.scale(1, NButton.TALL, 0, cy); }
            c.drawText(s, x0, base, tp);
            if (tall) c.restore();
            tp.setStyle(Paint.Style.FILL);
            return w;
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth();
            int glyph = Style.buttonGlyph(getContext());
            // NOW panel
            r.set(0, 2 * u, 370 * u, 268 * u); Style.plate(c, r, 10 * u, false, u);
            flat(c, "NOW", 26 * u, 36 * u, 30, reg, glyph, true, 0, 0);
            white(c, d == null ? "--°" : d.temp, 22 * u, 124 * u, d == null ? 150 : nowTs, 0, true, 0);
            if (d != null) {
                icon(c, d.icon, 244 * u, 24 * u, 112 * u);   // top-right corner, clear of the number
                txt(c, d.cond, 26 * u, 216 * u, 36, reg, true, 0, false);
                flat(c, d.feels, 26 * u, 250 * u, 28, reg, glyph, false, 0, 0);
            }
            // next hours, in a dark well
            float hx0 = 392 * u;
            r.set(hx0, 2 * u, W, 188 * u);
            tp.setColor(0xC0050505); c.drawRoundRect(r.left + 3 * u, r.top + 5 * u, r.right + 3 * u, r.bottom + 5 * u, 10 * u, 10 * u, tp);
            tp.setColor(0xFF08080A); c.drawRoundRect(r, 10 * u, 10 * u, tp);
            tp.setStyle(Paint.Style.STROKE); tp.setStrokeWidth(2 * u); tp.setColor(0xFF38383C); c.drawRoundRect(r, 10 * u, 10 * u, tp); tp.setStyle(Paint.Style.FILL);
            if (d != null && d.hours > 0) {
                float cw = (W - hx0) / Weather.HOURS;
                for (int i = 0; i < d.hours; i++) {
                    float cx = hx0 + cw * (i + 0.5f);
                    if (i > 0) c.drawLine(hx0 + cw * i, 20 * u, hx0 + cw * i, 170 * u, lp);
                    white(c, d.hTemp[i], cx, 42 * u, 40, 1, false, 1);
                    icon(c, d.hIcon[i], cx - 30 * u, 64 * u, 60 * u);
                    c.save(); c.scale(0.8f, 1, cx, 0);   // times 24% bigger, squeezed to 80% width so they fit
                    flat(c, d.hTime[i], cx, 156 * u, 35, reg, glyph, false, 1, 0);
                    c.restore();
                }
            }
            // warning (gold) or outlook (dark)
            boolean warn = d != null && d.warning.length() > 0;
            r.set(hx0, 200 * u, W, 268 * u); Style.plate(c, r, 10 * u, warn, u);
            if (d != null && strip.length() > 0) {
                icon(c, warn ? "warn" : d.trendIcon, hx0 + 18 * u, 210 * u, 48 * u);
                String s = strip;
                if (warn) flat(c, s, hx0 + 92 * u, 234 * u, 32, med, Style.TXT_DARK, false, 0, 1);
                else txt(c, s, hx0 + 92 * u, 234 * u, 32, med, false, 0, false);
            }
            // six days; today gold
            for (int i = 0; i < Weather.DAYS; i++) {
                float x0 = dx[i], cx = x0 + (dw - 3 * u) / 2; boolean sel = i == 0;
                r.set(x0, 282 * u, x0 + dw - 3 * u, 449 * u); Style.plate(c, r, 10 * u, sel, u);
                if (d == null || i >= d.days) continue;
                // "FRI 金": English (tall lettering) then the kanji, centred together
                float lw = nameW[i], lx = cx - (lw + 10 * u + jpW[i]) / 2;
                if (sel) flat(c, d.dName[i], lx, 312 * u, 30, reg, Style.TXT_DARK, true, 0, 0);
                else txt(c, d.dName[i], lx, 312 * u, 30, reg, true, 0, false);
                tp.setTypeface(med); tp.setTextSize(30 * u); tp.setLetterSpacing(0);
                Paint.FontMetrics fm = tp.getFontMetrics(); float base = 312 * u - (fm.ascent + fm.descent) / 2;
                tp.setStyle(Paint.Style.FILL_AND_STROKE); tp.setStrokeWidth(1 * u);
                if (sel) { tp.setColor(Style.TXT_DARK); tp.setShader(null); }
                else { tp.setShadowLayer(1.2f * u, 1.5f * u, 1.5f * u, 0xE0000000); Style.buttonText(tp, 312 * u, getContext()); }
                Style.jp(c, d.dJp[i], lx + lw + 10 * u, base, tp);
                tp.setShader(null); tp.clearShadowLayer(); tp.setStyle(Paint.Style.FILL); tp.setStrokeWidth(0);
                icon(c, d.dIcon[i], cx - 30 * u, 334 * u, 60 * u);
                // "16° / 7°": both bigger and bold (v5.1)
                float hw = hiW[i], bx = cx - (hw + loW[i]) / 2;
                tp.setStyle(Paint.Style.FILL_AND_STROKE); tp.setStrokeWidth(1.6f * u);
                if (sel) flat(c, d.dHi[i], bx, 420 * u, 38, med, Style.TXT_DARK, false, 0, 1.6f);
                else txt(c, d.dHi[i], bx, 420 * u, 38, med, false, 0, false);
                tp.setStyle(Paint.Style.FILL); tp.setStrokeWidth(0);
                flat(c, d.dLo[i], bx + hw, 420 * u, 34, med, sel ? 0xFF5A3C14 : glyph, false, 0, 1.2f);
            }
        }
    }
}
