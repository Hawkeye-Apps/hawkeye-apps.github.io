package com.elgrand.menu;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Two vertical L / R level meters drawn like the E51's stepped bar graphs
 *  (A/C fan speed, 瞬間燃費): dark maroon segments that light up, with a peak hold.
 *  Runs at 20 fps, so the frame, labels and unlit steps are drawn once into a cached bitmap and
 *  each frame only paints the lit steps with pre-built gradients (no allocation per frame). */
class VuMeter extends View {
    static final int SEGS = 16;
    /** Tap cycles: LED bar graph, classic gold analogue meters, dim spectrum (meters "off"). */
    static final int LED = 0, CLASSIC = 1, SPECTRUM = 2;
    int style = LED;
    static final int BANDS = 12;
    private final float[] band = new float[BANDS], bandShown = new float[BANDS];
    private boolean bandsLive;
    private final float[] needle = new float[2];
    private final java.util.Random rnd = new java.util.Random();
    private final RectF[] face = new RectF[2];
    private final float[] pivotY = new float[2];
    private float radius;
    private final Path path = new Path();
    private final float[] lvl = new float[2], peak = new float[2];
    private final long[] peakAt = new long[2];
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF[][] seg = new RectF[2][SEGS];
    private final Shader[] litShader = new Shader[SEGS];
    private final int[] glow = new int[SEGS];
    private Bitmap base;
    private int drawnL = -1, drawnR = -1, drawnPL = -1, drawnPR = -1;

    VuMeter(Context c) { super(c); tp.setTypeface(Style.fontMed(c)); Style.smooth(tp); }

    /** New readings 0..1. Fast attack, slower fall, peak held for ~1 s, like a real meter. */
    void set(float l, float rr) {
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < 2; i++) {
            float v = Math.max(0, Math.min(1, i == 0 ? l : rr));
            lvl[i] = v > lvl[i] ? v : Math.max(v, lvl[i] - 0.08f);   // instant rise, quick fall: lively movement
            if (lvl[i] >= peak[i]) { peak[i] = lvl[i]; peakAt[i] = now; }
            else if (now - peakAt[i] > 900) peak[i] = Math.max(lvl[i], peak[i] - 0.02f);
        }
        if (style == CLASSIC) {   // VU ballistics: the needle eases towards the level (~300 ms)
            boolean moved = false;
            for (int i = 0; i < 2; i++) {
                float t = Math.max(0, Math.min(1, i == 0 ? l : rr)), n = needle[i] + (t - needle[i]) * 0.32f;
                if (Math.abs(n - needle[i]) > 0.002f) moved = true;
                needle[i] = n;
            }
            if (moved) invalidate();
            return;
        }
        if (style == SPECTRUM) {
            float lv = Math.max(l, rr);
            for (int i = 0; i < BANDS; i++) {
                float target = bandsLive ? band[i] : lv * (0.55f + 0.45f * rnd.nextFloat()) * (1f - 0.35f * i / BANDS);
                bandShown[i] = target > bandShown[i] ? target : Math.max(target, bandShown[i] - 0.05f);
            }
            bandsLive = false;
            invalidate();
            return;
        }
        // only redraw when a lit step actually changes
        int a = Math.round(lvl[0] * SEGS), b = Math.round(lvl[1] * SEGS), pa = Math.round(peak[0] * SEGS), pb = Math.round(peak[1] * SEGS);
        if (a != drawnL || b != drawnR || pa != drawnPL || pb != drawnPR) invalidate();
    }

    /** Spectrum bands 0..1 for the dim frequency display (when the box can provide them). */
    void setBands(float[] b) { System.arraycopy(b, 0, band, 0, BANDS); bandsLive = true; }

    void setStyle(int st) { style = st; build(getWidth(), getHeight()); invalidate(); }

    private boolean baseDay;
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { build(w, h); }

    private void build(int w, int h) {
        if (base != null) { base.recycle(); base = null; }
        if (w <= 0 || h <= 0) return;
        baseDay = DayNight.isDay(getContext());
        float u = Style.u(this);
        r.set(0, 0, w - 3 * u, h - 5 * u);
        if (style == CLASSIC) { buildClassic(w, h, u); return; }
        if (style == SPECTRUM) { buildSpectrum(w, h, u); return; }
        float labH = 40 * u, padX = 14 * u, padT = 16 * u, colGap = 14 * u;
        float top = r.top + padT, bot = r.bottom - labH;
        float cw = (r.width() - 2 * padX - colGap) / 2;
        float sg = 3 * u, sh = (bot - top - (SEGS - 1) * sg) / SEGS;
        for (int ch = 0; ch < 2; ch++) {
            float x0 = r.left + padX + ch * (cw + colGap);
            for (int i = 0; i < SEGS; i++) { float y1 = bot - i * (sh + sg); seg[ch][i] = new RectF(x0, y1 - sh, x0 + cw, y1); }
        }
        for (int i = 0; i < SEGS; i++) {
            int a, b;
            if (i >= SEGS - 2) { a = 0xFFFFC8AE; b = 0xFFFF6A38; }        // top: red-orange
            else if (i >= SEGS - 5) { a = 0xFFFFF0C4; b = 0xFFFFB444; }   // upper: orange
            else { a = 0xFFFFFFFA; b = 0xFFFFE2B4; }                      // body: near-white warm
            glow[i] = i >= SEGS - 2 ? 0xFF6A38 : i >= SEGS - 5 ? 0xFFB444 : 0xFFD49A;
            litShader[i] = new LinearGradient(0, seg[0][i].top, 0, seg[0][i].bottom, a, b, Shader.TileMode.CLAMP);
        }
        // static layer: frame, unlit steps, labels
        base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(base);
        Style.plate(c, r, 10 * u, false, u);
        Shader off = new LinearGradient(0, 0, 0, sh, 0xFF4E201A, 0xFF30100C, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        for (int ch = 0; ch < 2; ch++) for (int i = 0; i < SEGS; i++) {
            RectF s = seg[ch][i];
            m.setTranslate(0, s.top); off.setLocalMatrix(m);
            p.setShader(off); c.drawRect(s, p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u)); p.setColor(0x40A08880);
            c.drawLine(s.left, s.top, s.right, s.top, p); p.setStyle(Paint.Style.FILL);
        }
        tp.setTextSize(30 * u); tp.setShadowLayer(1.2f * u, 1.5f * u, 1.5f * u, 0xE0000000);
        float cy = bot + labH / 2 + 2 * u;
        Style.buttonText(tp, cy, getContext());   // L / R labels follow day / night
        Paint.FontMetrics fm = tp.getFontMetrics();
        for (int ch = 0; ch < 2; ch++) {
            String lab = ch == 0 ? "L" : "R";
            RectF s = seg[ch][0];
            c.drawText(lab, s.centerX() - tp.measureText(lab) / 2, cy - (fm.ascent + fm.descent) / 2, tp);
        }
        tp.setShader(null);
        drawnL = drawnR = drawnPL = drawnPR = -1;
    }

    // ------------------------------------------------------------------ classic analogue
    // Scale is linear in voltage like a real VU meter: position = 10^(dB/20) / 10^(3/20).
    private static float pos(float db) { return (float) (Math.pow(10, db / 20.0) / Math.pow(10, 3 / 20.0)); }
    private static final float SWEEP = 96f;   // degrees, needle from -48 to +48

    private void buildClassic(int w, int h, float u) {
        base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(base);
        Style.plate(c, r, 10 * u, false, u);
        float pad = 9 * u, gap = 9 * u, ch = (r.height() - 2 * pad - gap) / 2;
        // back-lit amber face like a real VU meter (a touch deeper at night so it doesn't glare)
        int[] glow = baseDay ? new int[]{0xFFFFF0B0, 0xFFFFD478, 0xFFF0A040, 0xFFC8721E}
                             : new int[]{0xFFF2D890, 0xFFE8B45C, 0xFFD08A32, 0xFFA45A18};
        int ink = 0xFF16120C, red = 0xFFC0241A;
        for (int i = 0; i < 2; i++) {
            RectF f = new RectF(r.left + pad, r.top + pad + i * (ch + gap), r.right - pad, r.top + pad + i * (ch + gap) + ch);
            face[i] = f;
            float cx = f.centerX();
            p.setShader(new RadialGradient(cx, f.top + ch * 0.55f, Math.max(f.width(), ch) * 0.75f, glow, new float[]{0f, 0.45f, 0.8f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(f, 5 * u, 5 * u, p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f * u); p.setColor(0xFF7A4A18); c.drawRoundRect(f, 5 * u, 5 * u, p);       // window frame
            p.setStrokeWidth(1.2f * u); p.setColor(0x60FFF4D0);
            c.drawLine(f.left + 5 * u, f.top + 3 * u, f.right - 5 * u, f.top + 3 * u, p);
            // geometry: pivot just below the face, arc in the upper half
            radius = Math.min(f.width() * 0.52f, ch * 1.0f);
            pivotY[i] = f.bottom + radius * 0.06f;
            float py = pivotY[i], ra = radius * 0.80f;
            c.save(); c.clipRect(f);
            RectF arc = new RectF(cx - ra, py - ra, cx + ra, py + ra);
            float a0 = -90 - SWEEP / 2, aRed = a0 + SWEEP * pos(0);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStrokeWidth(2.2f * u); p.setColor(ink); c.drawArc(arc, a0, aRed - a0, false, p);
            RectF arcR = new RectF(cx - ra + 3 * u, py - ra + 3 * u, cx + ra - 3 * u, py + ra - 3 * u);
            p.setStrokeWidth(7 * u); p.setColor(red); c.drawArc(arcR, aRed, -90 + SWEEP / 2 - aRed, false, p);   // thick red band 0..+3
            float[] ticks = {-20, -10, -7, -5, -3, -2, -1, 0, 1, 2, 3};
            for (float db : ticks) {
                double ang = Math.toRadians(a0 + SWEEP * pos(db));
                boolean major = db == -20 || db == -10 || db == -5 || db == 0 || db == 3;
                float r0 = ra, r1 = ra + radius * (major ? 0.11f : 0.065f);
                p.setStrokeWidth((major ? 2.4f : 1.5f) * u); p.setColor(db > 0 ? red : ink);
                c.drawLine(cx + (float) Math.cos(ang) * r0, py + (float) Math.sin(ang) * r0, cx + (float) Math.cos(ang) * r1, py + (float) Math.sin(ang) * r1, p);
            }
            // a few big, bold numbers - no minus signs, as on the real thing
            tp.clearShadowLayer(); tp.setShader(null);
            tp.setStyle(Paint.Style.FILL_AND_STROKE); tp.setStrokeWidth(0.8f * u);
            tp.setTextSize(Math.max(15 * u, ch * 0.17f));
            Paint.FontMetrics fm = tp.getFontMetrics();
            String[] lab = {"20", "5", "0", "3"}; float[] ldb = {-20, -5, 0, 3};
            for (int k = 0; k < lab.length; k++) {
                double ang = Math.toRadians(a0 + SWEEP * pos(ldb[k]));
                float rr = ra + radius * 0.24f, tx = cx + (float) Math.cos(ang) * rr, ty = py + (float) Math.sin(ang) * rr;
                tp.setColor(ldb[k] > 0 ? red : ink);
                c.drawText(lab[k], tx - tp.measureText(lab[k]) / 2, ty - (fm.ascent + fm.descent) / 2, tp);
            }
            // red "VU" in the middle, - and + at the ends, small channel letter
            tp.setColor(red); tp.setTextSize(ch * 0.24f); tp.setStrokeWidth(1.1f * u);
            float vy = py - ra * 0.42f;
            String vu = "VU"; c.drawText(vu, cx - tp.measureText(vu) / 2, vy, tp);
            tp.setTextSize(ch * 0.2f);
            c.drawText("+", f.right - 7 * u - tp.measureText("+"), vy, tp);
            tp.setColor(ink); c.drawText("−", f.left + 7 * u, vy, tp);
            tp.setTextSize(ch * 0.14f); tp.setStrokeWidth(0.6f * u);
            c.drawText(i == 0 ? "L" : "R", f.left + 7 * u, f.top + 7 * u + ch * 0.12f, tp);
            tp.setStyle(Paint.Style.FILL);
            c.restore();
            p.setStyle(Paint.Style.FILL);
        }
    }
    private void drawClassic(Canvas c, float u) {
        for (int i = 0; i < 2; i++) {
            RectF f = face[i]; if (f == null) continue;
            float cx = f.centerX(), py = pivotY[i];
            double ang = Math.toRadians(-90 - SWEEP / 2 + SWEEP * Math.max(0, Math.min(1.04f, needle[i])));
            float len = radius * 0.98f, ex = cx + (float) Math.cos(ang) * len, ey = py + (float) Math.sin(ang) * len;
            c.save(); c.clipRect(f);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(3.2f * u); p.setColor(0x38000000); c.drawLine(cx + 2.5f * u, py, ex + 2.5f * u, ey + 2 * u, p);   // shadow on the face
            p.setStrokeWidth(2.4f * u); p.setColor(NEEDLE); c.drawLine(cx, py, ex, ey, p);
            p.setStyle(Paint.Style.FILL);
            // dark dome over the pivot, like the real movement
            float hr = f.height() * 0.17f;
            p.setShader(Style.vshader(py - hr, py, HUB, null));
            c.drawCircle(cx, py, hr, p); p.setShader(null);
            c.restore();
        }
    }
    private static final int NEEDLE = 0xFFB4281E;
    private static final int[] HUB = {0xFF4A4238, 0xFF1A1612};

    // ------------------------------------------------------------------ dim spectrum ("off")
    private final RectF well = new RectF();
    private void buildSpectrum(int w, int h, float u) {
        base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(base);
        p.setColor(0xFF050505); c.drawRoundRect(r, 8 * u, 8 * u, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * u); p.setColor(0xFF2A2A2E); c.drawRoundRect(r, 8 * u, 8 * u, p);
        p.setStyle(Paint.Style.FILL);
        well.set(r.left + 12 * u, r.top + 14 * u, r.right - 12 * u, r.bottom - 14 * u);
        p.setColor(0x30FFFFFF); c.drawRect(well.left, well.bottom, well.right, well.bottom + Math.max(1, u), p);   // faint baseline
    }
    private void drawSpectrum(Canvas c, float u) {
        int col = Style.buttonGlyph(getContext());
        float bw = well.width() / BANDS, gap = Math.max(1, bw * 0.28f);
        for (int i = 0; i < BANDS; i++) {
            float v = Math.max(0.02f, Math.min(1, bandShown[i]));
            float x = well.left + i * bw, top = well.bottom - well.height() * v;
            p.setColor((col & 0x00FFFFFF) | 0x55000000);             // dim: readable but not distracting
            c.drawRect(x + gap / 2, top, x + bw - gap / 2, well.bottom, p);
            p.setColor((col & 0x00FFFFFF) | 0x90000000);
            c.drawRect(x + gap / 2, top, x + bw - gap / 2, top + Math.max(1.5f * u, 2), p);   // brighter cap
        }
    }

    @Override protected void onDraw(Canvas c) {
        if (base != null && baseDay != DayNight.isDay(getContext())) build(getWidth(), getHeight());
        if (base == null) return;
        c.drawBitmap(base, 0, 0, null);
        float u = Style.u(this);
        if (style == CLASSIC) { drawClassic(c, u); return; }
        if (style == SPECTRUM) { drawSpectrum(c, u); return; }
        int[] litN = {Math.round(lvl[0] * SEGS), Math.round(lvl[1] * SEGS)};
        int[] pk = {Math.round(peak[0] * SEGS) - 1, Math.round(peak[1] * SEGS) - 1};
        for (int ch = 0; ch < 2; ch++) {
            for (int i = 0; i < SEGS; i++) {
                if (!(i < litN[ch] || (i == pk[ch] && pk[ch] >= 2))) continue;
                RectF s = seg[ch][i];
                p.setShader(null);
                p.setColor((glow[i] & 0x00FFFFFF) | 0x38000000);   // two-layer halo
                c.drawRect(s.left - 5f * u, s.top - 3.5f * u, s.right + 5f * u, s.bottom + 3.5f * u, p);
                p.setColor((glow[i] & 0x00FFFFFF) | 0x80000000);
                c.drawRect(s.left - 2.5f * u, s.top - 1.8f * u, s.right + 2.5f * u, s.bottom + 1.8f * u, p);
                p.setShader(litShader[i]); c.drawRect(s, p); p.setShader(null);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u)); p.setColor(0xFFFFFFFF);
                c.drawLine(s.left, s.top, s.right, s.top, p); p.setStyle(Paint.Style.FILL);
            }
        }
        drawnL = litN[0]; drawnR = litN[1]; drawnPL = pk[0] + 1; drawnPR = pk[1] + 1;
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (base != null) { base.recycle(); base = null; } }
}
