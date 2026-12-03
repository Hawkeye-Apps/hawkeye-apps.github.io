package com.elgrand.menu;

import android.content.Context;
import android.graphics.*;
import android.text.TextUtils;
import android.view.ViewGroup;

/** Media style 2: the grey "FM 一般情報" look — light title bar, three recessed panels,
 *  tall chevron buttons on the left, artwork and a big white italic title in the middle,
 *  preset-style rows on the right. Selection turns yellow, as on that screen. */
class GreyMedia extends ViewGroup {
    private final RectF artR = new RectF();
    private final android.text.TextPaint ellTp = new android.text.TextPaint();
    private android.text.TextPaint ellP(Paint p) { ellTp.set(p); return ellTp; }
    final NButton trkUp, trkDown, volUp, volDown, play;
    final NButton rArtist, rAlbum, rSource, rTime, rAction, rOpen, rStyle;
    String title = "", status = "";
    Bitmap art; boolean artIsIcon;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tb = new RectF(), pl = new RectF(), pm = new RectF(), pr = new RectF(), ar = new RectF();
    private Paint bgPaint;
    private static final int[] TITLE_BAR = {0xFFE6E6E6, 0xFFC4C4C4, 0xFF8E8E8E};

    GreyMedia(Context c) {
        super(c);
        setWillNotDraw(false);
        trkUp = btn(NButton.G_UP); trkDown = btn(NButton.G_DOWN);
        volUp = btn(NButton.G_UP2); volDown = btn(NButton.G_DOWN2);
        play = new NButton(c); play.grey = true; play.centerText = true; play.textFrac = 0.34f; play.glyph = NButton.G_PLAY;
        addView(play);
        rArtist = row("ARTIST", false); rAlbum = row("ALBUM", false); rSource = row("SOURCE", false);
        rTime = row("TIME", false); rAction = row(null, true); rOpen = row(null, true);
        rOpen.label("OPEN APP");
        rStyle = row(null, true); rStyle.label("STYLE 1");   // shares the last row with OPEN APP
        for (NButton b : new NButton[]{rArtist, rAlbum, rSource, rTime}) { b.setFocusable(false); b.setClickable(false); }
        Bitmap tile = BitmapFactory.decodeResource(getResources(), R.drawable.bg_tile);
        bgPaint = new Paint();
        bgPaint.setShader(new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        bgPaint.setColorFilter(new LightingColorFilter(0xFFFFFF, 0x3E3E3E));   // lift the mottled tile to mid grey
        tp.setTypeface(Style.fontMed(c));
    }

    private NButton btn(int g) { NButton b = new NButton(getContext()); b.grey = true; b.glyph = g; addView(b); return b; }
    private NButton row(String cap, boolean box) {
        NButton b = new NButton(getContext()); b.grey = true; b.caption = cap; b.box = box; b.textFrac = 0.4f; addView(b); return b;
    }


    // ------------------------------------------------------------------ geometry
    private float u() { return Style.u(getContext()); }

    private void geometry(int W, int H) {
        float v = H / 720f, u = u(), mx = W * 0.03f, gap = 16 * u;
        tb.set(mx, 12 * v, W - mx, 86 * v);
        float top = 102 * v, bot = H - 14 * v, aw = W - 2 * mx - 2 * gap;
        pl.set(mx, top, mx + aw * 0.22f, bot);
        pm.set(pl.right + gap, top, pl.right + gap + aw * 0.36f, bot);
        pr.set(pm.right + gap, top, W - mx, bot);
    }

    @Override protected void onMeasure(int ws, int hs) {
        int W = MeasureSpec.getSize(ws), H = MeasureSpec.getSize(hs);
        setMeasuredDimension(W, H);
        place(W, H, true);
    }
    @Override protected void onLayout(boolean ch, int l, int t, int r, int b) { place(r - l, b - t, false); }

    private void put(NButton v, float x0, float y0, float x1, float y1, boolean m) {
        if (m) v.measure(MeasureSpec.makeMeasureSpec((int) (x1 - x0), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((int) (y1 - y0), MeasureSpec.EXACTLY));
        else v.layout((int) x0, (int) y0, (int) x1, (int) y1);
    }

    private void place(int W, int H, boolean m) {
        geometry(W, H);
        float v = H / 720f, u = u();
        // left: two tall columns, each split into up / down
        float cw = Math.min(118 * u, (pl.width() - 3 * 22 * u) / 2), cg = 22 * u;
        float cx0 = pl.centerX() - cw - cg / 2, cx1 = pl.centerX() + cg / 2;
        float y0 = pl.top + 92 * v, y1 = pl.bottom - 18 * v, mid = (y0 + y1) / 2;
        put(trkUp, cx0, y0, cx0 + cw, mid - 5 * v, m); put(trkDown, cx0, mid + 5 * v, cx0 + cw, y1, m);
        put(volUp, cx1, y0, cx1 + cw, mid - 5 * v, m); put(volDown, cx1, mid + 5 * v, cx1 + cw, y1, m);
        // middle: play button at the bottom
        float bh = 100 * v;
        put(play, pm.left + 34 * u, pm.bottom - 18 * v - bh, pm.right - 34 * u, pm.bottom - 18 * v, m);
        // right: six preset-style rows
        float ry0 = pr.top + 76 * v, ry1 = pr.bottom - 18 * v, rg = 6 * v;
        float rh = (ry1 - ry0 - 5 * rg) / 6;
        NButton[] rows = {rArtist, rAlbum, rSource, rTime, rAction};
        for (int i = 0; i < 5; i++) {
            float y = ry0 + i * (rh + rg);
            put(rows[i], pr.left + 20 * u, y, pr.right - 20 * u, y + rh, m);
        }
        // last row split in two: OPEN APP | STYLE 1
        float y = ry0 + 5 * (rh + rg), x0 = pr.left + 20 * u, x1 = pr.right - 20 * u, half = (x1 - x0 - 10 * u) / 2;
        put(rOpen, x0, y, x0 + half, y + rh, m);
        put(rStyle, x1 - half, y, x1, y + rh, m);
    }

    // ------------------------------------------------------------------ drawing
    @Override protected void onDraw(Canvas c) {
        int W = getWidth(), H = getHeight();
        geometry(W, H);
        float u = u(), v = H / 720f;
        c.drawRect(0, 0, W, H, bgPaint);

        // title bar
        p.setShader(Style.vshader(tb.top, tb.bottom, TITLE_BAR, null));
        c.drawRect(tb, p); p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * u); p.setColor(0xFF3A3A3A); c.drawRect(tb, p); p.setStyle(Paint.Style.FILL);
        tp.setShader(null); tp.setTextSkewX(0); tp.setLetterSpacing(0.03f);
        tp.setColor(0xFFFFFFFF); tp.setShadowLayer(2 * u, 2 * u, 2 * u, 0xD0202020);
        tp.setTextSize(50 * u);
        float bx = tb.left + 24 * u, by = mid(tb.centerY());
        c.drawText("MEDIA", bx, by, tp); bx += tp.measureText("MEDIA") + 22 * u;
        bx += Style.jp(c, "メディア", bx, by, tp) + 30 * u;   // narrow, packed Japanese, as in the other headers
        float cwid = 0;   // no clock: only the home screen shows the time
        if (status.length() > 0) {
            tp.setTextSize(28 * u); tp.setColor(0xFF2A2A2A); tp.clearShadowLayer();
            CharSequence st = TextUtils.ellipsize(status, ellP(tp), tb.right - 60 * u - cwid - bx, TextUtils.TruncateAt.END);
            c.drawText(st, 0, st.length(), bx, mid(tb.centerY()), tp);
        }

        // panels
        panel(c, pl, "選曲 / 音量", u, v);
        panel(c, pm, "再生中", u, v);
        panel(c, pr, "情報", u, v);

        // artwork
        float as = Math.min(pm.width() - 80 * u, 0.32f * H);
        ar.set(pm.centerX() - as / 2, pm.top + 78 * v, pm.centerX() + as / 2, pm.top + 78 * v + as);
        p.setColor(0xFF1A1A1A); c.drawRect(ar.left - 4 * u, ar.top - 4 * u, ar.right + 4 * u, ar.bottom + 4 * u, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * u); p.setColor(0xFFA0A0A0);
        c.drawRect(ar.left - 5 * u, ar.top - 5 * u, ar.right + 5 * u, ar.bottom + 5 * u, p); p.setStyle(Paint.Style.FILL);
        if (art != null) {
            RectF a = artR; a.set(ar);
            if (artIsIcon) a.inset(as * 0.25f, as * 0.25f);
            else {
                float sc = Math.min(a.width() / art.getWidth(), a.height() / art.getHeight());
                float w = art.getWidth() * sc, h = art.getHeight() * sc;
                a.set(a.centerX() - w / 2, a.centerY() - h / 2, a.centerX() + w / 2, a.centerY() + h / 2);
            }
            if (Style.isPixel(art)) p.setFilterBitmap(false);
            c.drawBitmap(art, null, a, p);
            p.setColorFilter(null); p.setFilterBitmap(true);
        }

        // big white italic title (like "80.0 MHz"), up to two lines
        float tTop = ar.bottom + 14 * v, tBot = play.getTop() - 10 * v, tw = pm.width() - 40 * u;
        bigTitle(c, title, pm.centerX(), tTop, tBot, tw, u);
    }

    private void panel(Canvas c, RectF r, String head, float u, float v) {
        p.setColor(0x26000000); c.drawRect(r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3 * u); p.setColor(0xFF1C1C1C); c.drawRect(r, p);
        p.setStrokeWidth(1.6f * u); p.setColor(0xFFA8A8A8);
        c.drawRect(r.left + 4 * u, r.top + 4 * u, r.right - 4 * u, r.bottom - 4 * u, p);
        p.setStyle(Paint.Style.FILL);
        tp.setTextSkewX(0); tp.setLetterSpacing(0.04f);
        tp.setTextSize(40 * u); tp.setColor(0xFFF2F2F2); tp.setShadowLayer(1.5f * u, 1.5f * u, 1.5f * u, 0xC0202020);
        float w = tp.measureText(head);
        c.drawText(head, r.centerX() - w / 2, mid(r.top + 44 * v), tp);
    }

    private void bigTitle(Canvas c, String s, float cx, float top, float bot, float maxW, float u) {
        if (s == null || s.length() == 0 || bot <= top) return;
        tp.setColor(0xFFFFFFFF); tp.setShadowLayer(2 * u, 2.5f * u, 2.5f * u, 0xE0101010);
        tp.setTextSkewX(-0.2f); tp.setLetterSpacing(0.02f);
        tp.setStyle(Paint.Style.FILL_AND_STROKE); tp.setStrokeWidth(1.4f * u);   // heavy, like the frequency read-out
        float h = bot - top;
        float ts = Math.min(56 * u, h * 0.8f);
        tp.setTextSize(ts);
        while (tp.measureText(s) > maxW && ts > 36 * u) { ts *= 0.95f; tp.setTextSize(ts); }
        if (tp.measureText(s) <= maxW) {
            c.drawText(s, cx - tp.measureText(s) / 2, mid(top + h / 2), tp);
        } else {   // two lines, split at the space nearest the middle
            ts = Math.min(ts, h * 0.42f); tp.setTextSize(ts);
            int best = -1;
            for (int i = 0; i < s.length(); i++) if (s.charAt(i) == ' ' && (best < 0 || Math.abs(i - s.length() / 2) < Math.abs(best - s.length() / 2))) best = i;
            String a = best < 0 ? s : s.substring(0, best), b = best < 0 ? "" : s.substring(best + 1);
            android.text.TextPaint t2 = new android.text.TextPaint(tp);
            CharSequence la = TextUtils.ellipsize(a, t2, maxW, TextUtils.TruncateAt.END), lb = TextUtils.ellipsize(b, t2, maxW, TextUtils.TruncateAt.END);
            float lh = ts * 1.15f, y = top + h / 2 - lh / 2;
            c.drawText(la, 0, la.length(), cx - tp.measureText(la, 0, la.length()) / 2, mid(y), tp);
            c.drawText(lb, 0, lb.length(), cx - tp.measureText(lb, 0, lb.length()) / 2, mid(y + lh), tp);
        }
        tp.setStyle(Paint.Style.FILL); tp.setStrokeWidth(0); tp.setTextSkewX(0);
    }

    private float mid(float cy) { Paint.FontMetrics fm = tp.getFontMetrics(); return cy - (fm.ascent + fm.descent) / 2; }
}
