package com.elgrand.obd;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Calendar;
import java.util.TimeZone;

/** E51 Elgrand Apps Spec values (sections 1–9) and drawing helpers. */
final class Theme {
    // Palette (section 2)
    static final int DAY_TOP = 0xFFF4F4EE, DAY_BOT = 0xFFB4B4AE, DAY_GLYPH = 0xFFE2E2DC;
    static final int NIGHT_TOP = 0xFFFFAE66, NIGHT_BOT = 0xFFEC6E18, ORANGE = 0xFFFF8E3A, NIGHT_RULE = 0xFFCC7438;
    static final int TXT_DARK = 0xFF2A1A0C, READ_TOP = 0xFFF2EFE8, READ_BOT = 0xFFC9C5BC, SUB = 0xFFCDCBC4;
    static final int GREEN = 0xFF7CE08A, RED = 0xFFE86A5A, GREY = 0xFF8A8A8A;
    static final float[] BAR_POS = {0f, .5f, 1f};
    static final int[] PLATE = {0xFF5E5E62, 0xFF323236, 0xFF141416, 0xFF050506};
    static final float[] PLATE_POS = {0f, .08f, .45f, 1f};
    static final int[] GOLD = {0xFFFFFAD2, 0xFFFFE676, 0xFFF8B832, 0xFFB86A0C};
    static final float[] GOLD_POS = {0f, .2f, .58f, 1f};
    static final int[] BAR_DAY = {0xFFFFF480, 0xFFFFE548, 0xFFF6C92C};
    static final int[] BAR_NIGHT = {0xFFFFF6B4, 0xFFFDE690, 0xFFF4CC66};

    // Day / night (section 3)
    static final int DN_AUTO = 0, DN_TIMES = 1, DN_DAY = 2, DN_NIGHT = 3;
    static boolean night;
    static int dnMode = DN_AUTO, dnDay = 7 * 60, dnNight = 19 * 60;

    static Typeface med, reg;
    static float u = 1f;
    private static Bitmap tile;

    static void init(Context c) {
        try { med = Typeface.createFromAsset(c.getAssets(), "fonts/mplus_med.ttf"); } catch (Exception e) { med = Typeface.DEFAULT_BOLD; }
        try { reg = Typeface.createFromAsset(c.getAssets(), "fonts/mplus_reg.ttf"); } catch (Exception e) { reg = Typeface.DEFAULT; }
        try { tile = BitmapFactory.decodeStream(c.getAssets().open("bg_oem.png")); } catch (Exception e) { tile = null; }
        SharedPreferences p = c.getSharedPreferences("obd", 0);
        dnMode = p.getInt("dn_mode", DN_AUTO);
        dnDay = p.getInt("dn_day", 7 * 60);
        dnNight = p.getInt("dn_night", 19 * 60);
        sunLat = Math.round(p.getFloat("sun_lat", 52.5f) * 10) / 10.0; sunLon = Math.round(p.getFloat("sun_lon", -1.5f) * 10) / 10.0;
        night = computeNight();
    }

    static void saveDn(Context c) {
        c.getSharedPreferences("obd", 0).edit().putInt("dn_mode", dnMode).putInt("dn_day", dnDay).putInt("dn_night", dnNight).apply();
    }

    static int top() { return night ? NIGHT_TOP : DAY_TOP; }
    static int bot() { return night ? NIGHT_BOT : DAY_BOT; }
    static int glyph() { return night ? ORANGE : DAY_GLYPH; }
    static int rule() { return night ? NIGHT_RULE : DAY_GLYPH; }

    // ---------------------------------------------------------------- sunrise / sunset (NOAA)

    private static long cacheT; private static int[] cacheSun;

    /** Where sunrise / sunset are worked out for: middle of England until the trip recorder's GPS gives a position
     *  (kept rounded to 0.1°, on the head unit only). */
    static double sunLat = 52.5, sunLon = -1.5;

    /** New GPS position for day / night: stored rounded to 0.1° when it moves by that much. */
    static void place(Context c, double lat, double lon) {
        lat = Math.round(lat * 10) / 10.0; lon = Math.round(lon * 10) / 10.0;
        if (Math.abs(lat - sunLat) < 0.05 && Math.abs(lon - sunLon) < 0.05) return;
        sunLat = lat; sunLon = lon; cacheSun = null;
        c.getSharedPreferences("obd", 0).edit().putFloat("sun_lat", (float) lat).putFloat("sun_lon", (float) lon).apply();
    }

    /** Today's sunrise and sunset, minutes after local midnight. */
    static int[] sun() {
        long now = System.currentTimeMillis();
        if (cacheSun != null && now - cacheT < 30000) return cacheSun;
        Calendar c = Calendar.getInstance();
        int doy = c.get(Calendar.DAY_OF_YEAR);
        double lat = sunLat, lon = sunLon;
        double g = 2 * Math.PI / 365.0 * (doy - 1 + 0.5);
        double eq = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g) - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g));
        double decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g) + 0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g);
        double la = Math.toRadians(lat);
        double ha = Math.toDegrees(Math.acos(Math.cos(Math.toRadians(90.833)) / (Math.cos(la) * Math.cos(decl)) - Math.tan(la) * Math.tan(decl)));
        double tz = TimeZone.getDefault().getOffset(now) / 60000.0;
        int rise = (int) Math.round(720 - 4 * (lon + ha) - eq + tz);
        int set = (int) Math.round(720 - 4 * (lon - ha) - eq + tz);
        cacheSun = new int[] {rise, set}; cacheT = now;
        return cacheSun;
    }

    static boolean computeNight() {
        if (dnMode == DN_DAY) return false;
        if (dnMode == DN_NIGHT) return true;
        Calendar c = Calendar.getInstance();
        int m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        int d, n;
        if (dnMode == DN_TIMES) { d = dnDay; n = dnNight; } else { int[] s = sun(); d = s[0]; n = s[1]; }
        return m < d || m >= n;
    }

    static String num(float v, int dp) { return Param.num(v, dp); }

    static String hhmm(int m) { return String.format(java.util.Locale.UK, "%02d:%02d", (m / 60) % 24, m % 60); }

    // ---------------------------------------------------------------- gradient cache (PX5: no new shaders every frame)

    private static final class GKey {
        float y0, y1; int[] cols; float[] pos; int c0, c1;
        @Override public boolean equals(Object o) {
            GKey k = (GKey) o;
            return k.y0 == y0 && k.y1 == y1 && k.cols == cols && k.pos == pos && k.c0 == c0 && k.c1 == c1;
        }
        @Override public int hashCode() {
            return ((Float.floatToIntBits(y0) * 31 + Float.floatToIntBits(y1)) * 31 + System.identityHashCode(cols)) * 31 + c0 * 7 + c1;
        }
    }
    private static final java.util.HashMap<GKey, Shader> gcache = new java.util.HashMap<>();
    private static final GKey probe = new GKey();

    /** Vertical gradient from y0 to y1, made once and reused (UI thread only). */
    static Shader vgrad(float y0, float y1, int[] cols, float[] pos) { return vg(y0, y1, cols, pos, 0, 0); }
    static Shader vgrad(float y0, float y1, int c0, int c1) { return vg(y0, y1, null, null, c0, c1); }

    private static Shader vg(float y0, float y1, int[] cols, float[] pos, int c0, int c1) {
        probe.y0 = y0; probe.y1 = y1; probe.cols = cols; probe.pos = pos; probe.c0 = c0; probe.c1 = c1;
        Shader s = gcache.get(probe);
        if (s == null) {
            if (gcache.size() > 600) gcache.clear();          // scrolling lists make new positions; keep the cache small
            s = cols != null ? new LinearGradient(0, y0, 0, y1, cols, pos, Shader.TileMode.CLAMP)
                             : new LinearGradient(0, y0, 0, y1, c0, c1, Shader.TileMode.CLAMP);
            GKey k = new GKey(); k.y0 = y0; k.y1 = y1; k.cols = cols; k.pos = pos; k.c0 = c0; k.c1 = c1;
            gcache.put(k, s);
        }
        return s;
    }

    static void clearCache() { gcache.clear(); }

    // ---------------------------------------------------------------- background (section 8)

    private static final Paint bgPaint = new Paint();
    private static boolean bgNight;
    private static boolean bgReady;

    static void background(Canvas c, int w, int h) {
        if (tile == null) { c.drawColor(night ? 0xFF0C0C0C : 0xFF1E1E1E); return; }
        if (!bgReady || bgNight != night) {
            bgPaint.setShader(new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            bgPaint.setFilterBitmap(false);
            bgPaint.setColorFilter(new LightingColorFilter(night ? 0x575757 : 0xDEDEDE, 0));
            bgNight = night; bgReady = true;
        }
        c.drawRect(0, 0, w, h, bgPaint);
    }

    // ---------------------------------------------------------------- text

    static Paint text(Typeface tf, float size) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(tf); p.setTextSize(size);
        p.setSubpixelText(true); p.setHinting(Paint.HINTING_OFF);
        return p;
    }

    /** Vertical gradient centred on cy (± 0.42 × size). */
    static void grad(Paint p, float cy, int top, int bot) {
        float s = p.getTextSize();
        p.setShader(vgrad(cy - .42f * s, cy + .42f * s, top, bot));
    }

    /** Baseline so text is centred on cy. */
    static float base(Paint p, float cy) {
        Paint.FontMetrics fm = p.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2f;
    }

    /** Text 15% taller at the same width (section 1). Returns the width. */
    static float tall(Canvas c, String s, float x, float cy, Paint p) {
        c.save();
        c.scale(1f, 1.15f, 0, cy);
        c.drawText(s, x, base(p, cy), p);
        c.restore();
        return p.measureText(s);
    }

    static void headerShadow(Paint p) { p.setShadowLayer(1.6f * u, 2.2f * u, 2.2f * u, 0xF0000000); }
    static void buttonShadow(Paint p) { p.setShadowLayer(1.2f * u, 1.5f * u, 1.5f * u, 0xE0000000); }

    private static final Rect tb = new Rect();

    /** Packed narrow Japanese (section 5): kana 42%, kanji 65%, placed by ink width. */
    static float jpWidth(String s, Paint p) {
        float w = 0, gap = .035f * p.getTextSize();
        for (int i = 0; i < s.length(); i++) {
            p.getTextBounds(s, i, i + 1, tb);
            w += tb.width() * scaleFor(s.charAt(i)) + (i > 0 ? gap : 0);
        }
        return w;
    }

    static float jp(Canvas c, String s, float x, float cy, Paint p) {
        float gap = .035f * p.getTextSize(), by = base(p, cy), x0 = x;
        for (int i = 0; i < s.length(); i++) {
            p.getTextBounds(s, i, i + 1, tb);
            float sx = scaleFor(s.charAt(i));
            c.save();
            c.translate(x, 0);
            c.scale(sx, 1f);
            c.drawText(s, i, i + 1, -tb.left, by, p);
            c.restore();
            x += tb.width() * sx + gap;
        }
        return x - x0 - gap;
    }

    private static float scaleFor(char ch) { return ch >= 0x4E00 ? .65f : .42f; }

    // ---------------------------------------------------------------- plates (section 6)

    private static final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF rf = new RectF();

    static void plate(Canvas c, RectF r, boolean gold) {
        float rad = Math.min(10 * u, .2f * r.height());
        fill.setShader(null);
        fill.setColor(0xC0050505);
        rf.set(r.left + 3 * u, r.top + 5 * u, r.right + 3 * u, r.bottom + 5 * u);
        c.drawRoundRect(rf, rad, rad, fill);
        fill.setShader(vgrad(r.top, r.bottom, gold ? GOLD : PLATE, gold ? GOLD_POS : PLATE_POS));
        c.drawRoundRect(r, rad, rad, fill);
        fill.setShader(null);
        if (!gold) {
            fill.setColor(0x40FFFFFF);
            c.drawRect(r.left + rad, r.top + 1.5f * u, r.right - rad, r.top + 2.5f * u, fill);
        }
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(2 * u);
        edge.setColor(gold ? 0xFF7A5210 : 0xFF38383C);
        rf.set(r.left + u, r.top + u, r.right - u, r.bottom - u);
        c.drawRoundRect(rf, rad, rad, edge);
    }

    /** Dark read-out well. */
    static void well(Canvas c, RectF r) {
        fill.setShader(vgrad(r.top, r.bottom, 0xFF060606, 0xFF141416));
        c.drawRoundRect(r, 8 * u, 8 * u, fill);
        fill.setShader(null);
        edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(1.5f * u); edge.setColor(0xFF4A4A50);
        c.drawRoundRect(r, 8 * u, 8 * u, edge);
    }

    /** Hint bar (section 7). */
    static void bar(Canvas c, RectF r) {
        fill.setShader(null); fill.setColor(0xC0050505);
        rf.set(r.left + 3 * u, r.top + 4 * u, r.right + 3 * u, r.bottom + 4 * u);
        c.drawRoundRect(rf, 4 * u, 4 * u, fill);
        int[] col = night ? BAR_NIGHT : BAR_DAY;
        fill.setShader(vgrad(r.top, r.bottom, col, BAR_POS));
        c.drawRoundRect(r, 4 * u, 4 * u, fill);
        fill.setShader(null);
        edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(2 * u); edge.setColor(0xFFD8962E);
        rf.set(r.left + u, r.top + u, r.right - u, r.bottom - u);
        c.drawRoundRect(rf, 4 * u, 4 * u, edge);
    }

    // ---------------------------------------------------------------- small glyphs

    private static final Path path = new Path();

    static void tick(Canvas c, float cx, float cy, float s, int color) {
        edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(.16f * s); edge.setColor(color);
        edge.setStrokeCap(Paint.Cap.ROUND); edge.setStrokeJoin(Paint.Join.ROUND);
        path.reset();
        path.moveTo(cx - .38f * s, cy + .02f * s); path.lineTo(cx - .1f * s, cy + .3f * s); path.lineTo(cx + .42f * s, cy - .32f * s);
        c.drawPath(path, edge);
        edge.setStrokeCap(Paint.Cap.BUTT);
    }

    static void cross(Canvas c, float cx, float cy, float s, int color) {
        edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(.16f * s); edge.setColor(color); edge.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(cx - .3f * s, cy - .3f * s, cx + .3f * s, cy + .3f * s, edge);
        c.drawLine(cx + .3f * s, cy - .3f * s, cx - .3f * s, cy + .3f * s, edge);
        edge.setStrokeCap(Paint.Cap.BUTT);
    }

    static void dot(Canvas c, float cx, float cy, float r, int color) {
        fill.setShader(null); fill.setColor(color);
        c.drawCircle(cx, cy, r, fill);
    }

    /** Blocky cog on a 38-cell grid, tinted. */
    private static final Path cogHole = new Path();

    /** Settings cog: eight square-ish teeth round a solid ring with a hole (the plate shows through). */
    static void cog(Canvas c, RectF r, int color) {
        float s = r.height(), cx = r.centerX(), cy = r.centerY();
        float R = .30f * s, rr = .225f * s, hole = .085f * s;
        path.reset();
        for (int i = 0; i < 8; i++) {
            double a = 2 * Math.PI * i / 8;
            double[][] p = {{-.20, rr}, {-.13, R}, {.13, R}, {.20, rr}};
            for (int k = 0; k < 4; k++) {
                float x = cx + (float) (p[k][1] * Math.cos(a + p[k][0])), y = cy + (float) (p[k][1] * Math.sin(a + p[k][0]));
                if (i == 0 && k == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
        }
        path.close();
        path.addCircle(cx, cy, rr * 1.02f, Path.Direction.CW);
        path.setFillType(Path.FillType.WINDING);
        cogHole.reset(); cogHole.addCircle(cx, cy, hole, Path.Direction.CW);
        path.op(cogHole, Path.Op.DIFFERENCE);
        fill.setShader(null); fill.setColor(color);
        c.drawPath(path, fill);
    }

    /** BT Music v2.5 back arrow (addendum): U-turn with left arrowhead. */
    static void back(Canvas c, RectF r, int color) {
        float s = .3f * r.height(), cx = r.centerX() - .0f * s, cy = r.centerY(), w = .22f * s;
        edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(w); edge.setColor(color);
        c.drawLine(cx - .55f * s, cy - .55f * s, cx + .55f * s, cy - .55f * s, edge);
        c.drawLine(cx - .2f * s, cy + .55f * s, cx + .55f * s, cy + .55f * s, edge);
        rf.set(cx + .05f * s, cy - .55f * s, cx + 1.05f * s, cy + .55f * s);
        c.drawArc(rf, -90, 180, false, edge);
        fill.setShader(null); fill.setColor(color);
        path.reset();
        path.moveTo(cx - 1.05f * s, cy - .55f * s); path.lineTo(cx - .45f * s, cy - 1.05f * s); path.lineTo(cx - .45f * s, cy - .05f * s); path.close();
        c.drawPath(path, fill);
    }
}
