package com.elgrand.menu;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.view.View;

final class Style {
    static final int ORANGE = 0xFFFFB444, RULE = 0xFFD29C52, TXT_DARK = 0xFF2A1A0C;
    /** Nissan text: light amber at the top shading to deeper orange at the base. */
    static final int TXT_TOP = 0xFFFFD682, TXT_BOT = 0xFFF49A22;   // nudged from orange towards yellow
    static final int[] DARK = {0xFF5E5E62, 0xFF323236, 0xFF141416, 0xFF050506};   // blacker, like the E51 menu buttons
    static final float[] DARK_POS = {0f, 0.08f, 0.45f, 1f};
    static final int[] SEL = {0xFFFFFAD2, 0xFFFFE676, 0xFFF8B832, 0xFFB86A0C};   // yellower, stronger light-to-dark sweep
    static final float[] SEL_POS = {0f, 0.2f, 0.58f, 1f};
    static final int[] BAR = {0xFFFFF6B4, 0xFFFDE690, 0xFFF4CC66};   // night: pale lemon, like the 車両状態設定 hint bar
    static final int[] BAR_DAY = {0xFFFFF480, 0xFFFFE548, 0xFFF6C92C};   // day: brighter, more yellow (OEM by day)
    static Context app;   // set by App, for day / night checks in static drawing
    private static Typeface reg, med;

    /** M+ 1p Regular: button and row labels. */
    static Typeface font(Context c) {
        if (reg == null) {
            try { reg = Typeface.createFromAsset(c.getAssets(), "fonts/MPLUS1p-Regular.ttf"); }
            catch (Exception e) { reg = Typeface.DEFAULT; }
        }
        return reg;
    }
    /** M+ 1p Medium: titles, clock, bar text. */
    static Typeface fontMed(Context c) {
        if (med == null) {
            try { med = Typeface.createFromAsset(c.getAssets(), "fonts/MPLUS1p-Medium.ttf"); }
            catch (Exception e) { med = Typeface.DEFAULT_BOLD; }
        }
        return med;
    }

    /** Home-screen button height and row gap for this screen, so other screens can match them. */
    // E51 spec section 4 (on the 720-high grid): header 144u, 2 x 3 plates (rows 18u, columns 30u apart),
    // hint bar 98u tall, 19u below the grid and 20u above the bottom edge.
    static final float HEADER_H = 102,   // v4.8: header 14u higher (gap to the top edge halved)
            BAR_H = 125, BAR_TOP = 720 - 20 - BAR_H, GRID_TOP = HEADER_H,
            GRID_BOT = BAR_TOP - 19, ROW_GAP = 18, COL_GAP = 30;
    static int homeH(Context c) {
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        float v = Math.min(dm.widthPixels, dm.heightPixels) / 720f;
        return (int) (((GRID_BOT - GRID_TOP) - 2 * ROW_GAP) / 3f * v);
    }
    static int homeGap(Context c) {
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        return (int) (ROW_GAP * Math.min(dm.widthPixels, dm.heightPixels) / 720f);
    }
    /** Text size the home buttons ended up using (0 until the home screen has laid out). */
    static float homeTs;

    /** Even letter shapes and spacing: place glyphs at sub-pixel positions and don't snap stems to whole pixels. */
    static void smooth(Paint p) {
        p.setSubpixelText(true);
        p.setHinting(Paint.HINTING_OFF);
    }

    // ---- early-2000s custom icons (E51 spec section 9) ----
    private static final java.util.WeakHashMap<Bitmap, Boolean> PIXEL = new java.util.WeakHashMap<>();
    private static final android.util.SparseArray<ColorFilter> TINTS = new android.util.SparseArray<>();
    /** Loads one of the app's own 38-cell icons and marks it to be drawn blocky and tinted. */
    private static final android.util.SparseArray<Bitmap> PIXEL_CACHE = new android.util.SparseArray<>();
    /** Single-colour glyph icon (bar cog, Wi-Fi): drawn blocky and tinted with the day/night glyph colour. */
    static Bitmap pixel(Context c, int res) { return load(c, res, Boolean.TRUE); }
    /** OEM-style 3D colour icon (button plates): drawn blocky, colours kept day and night. */
    static Bitmap pixel3d(Context c, int res) { return load(c, res, Boolean.FALSE); }
    private static Bitmap load(Context c, int res, Boolean tinted) {
        Bitmap b = PIXEL_CACHE.get(res);
        if (b != null) return b;
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inScaled = false;
        b = BitmapFactory.decodeResource(c.getResources(), res, o);
        if (b != null) { PIXEL.put(b, tinted); PIXEL_CACHE.put(res, b); }
        return b;
    }
    static boolean isPixel(Bitmap b) { return b != null && PIXEL.containsKey(b); }
    static boolean isTinted(Bitmap b) { return b != null && Boolean.TRUE.equals(PIXEL.get(b)); }
    /** White artwork takes the colour; black details and the dark outline stay dark. */
    static ColorFilter tint(int color) {
        ColorFilter f = TINTS.get(color);
        if (f == null) { f = new LightingColorFilter(color & 0xFFFFFF, 0); TINTS.put(color, f); }
        return f;
    }

    /** Daytime button lettering: off-white shading to a light grey, as on the E51 by day. */
    static final int DAY_TOP = 0xFFF4F4EE, DAY_BOT = 0xFFB4B4AE, DAY_GLYPH = 0xFFE2E2DC;   // Elgrand Theme Spec baseline
    private static final int[] DAY_TXT = {DAY_TOP, DAY_BOT}, AMB_TXT = {TXT_TOP, TXT_BOT};

    /** Text on an unselected button: off-white by day, amber at night. */
    static void buttonText(Paint p, float cy, Context c) {
        if (DayNight.isDay(c)) {
            float h = p.getTextSize() * 0.42f;
            p.setShader(vshader(cy - h, cy + h, DAY_TXT, null));
        } else amber(p, cy);
    }
    /** Page titles and clock: off-white by day, amber at night (matches the button lettering). */
    static void headerText(Paint p, float cy, Context c) { buttonText(p, cy, c); }
    /** The five ruled lines in the header: #E2E2DC by day, #D29C52 at night. */
    static int headerRule(Context c) { return DayNight.isDay(c) ? DAY_GLYPH : RULE; }
    /** OEM header drop shadow (stronger than the standard text shadow). */
    static void headerShadow(Paint p, float u) { p.setShadowLayer(1.6f * u, 2.2f * u, 2.2f * u, 0xF0000000); }

    /** Flat colour for symbols on unselected buttons (play, chevrons, VOL...). */
    static int buttonGlyph(Context c) { return DayNight.isDay(c) ? DAY_GLYPH : ORANGE; }

    /** Applies the amber top-to-bottom text gradient for text centred on cy at the paint's current size. */
    static void amber(Paint p, float cy) {
        float h = p.getTextSize() * 0.42f;
        p.setShader(vshader(cy - h, cy + h, AMB_TXT, null));
    }

    /** Scale unit: the design is drawn on a 1280x720 grid. */
    static float u(Context c) {
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int w = Math.max(dm.widthPixels, dm.heightPixels), h = Math.min(dm.widthPixels, dm.heightPixels);
        return Math.min(h / 720f, w / 1100f);
    }
    static float u(View v) { return u(v.getContext()); }

    /** Japanese like the OEM's narrow, blocky lettering: each character placed by its ink width (side bearings removed,
     *  small fixed gap), squeezed sideways - kana to JP_SX, kanji (more strokes) to KANJI_SX - height unchanged.
     *  Returns the width used. Pass c == null to measure only. No allocations. */
    static final float JP_SX = 0.42f, KANJI_SX = 0.65f, JP_GAP = 0.035f;
    private static final Rect JR = new Rect();
    static float jp(Canvas c, String s, float x, float base, Paint p) {
        float size = p.getTextSize(), x0 = x;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            float k = ch >= 0x4E00 && ch <= 0x9FFF ? KANJI_SX : JP_SX;
            p.getTextBounds(s, i, i + 1, JR);
            if (JR.width() <= 0) { x += size * 0.25f * k; continue; }
            if (c != null) { c.save(); c.scale(k, 1, x, 0); c.drawText(s, i, i + 1, x - JR.left, base, p); c.restore(); }
            x += JR.width() * k + JP_GAP * size;
        }
        return Math.max(0, x - x0 - JP_GAP * size);
    }

    static Drawable bg(Context c) {
        // OEM-match grain (bg_oem.png), drawn 1:1 with no filtering so the specks stay crisp
        return new Background(c);
    }

    /** Tiled OEM grain, 1:1 and unfiltered: 13% darker by day, almost black at night (like the E51 at night). */
    static final class Background extends Drawable {
        static final ColorFilter DAY = new LightingColorFilter(0xDEDEDE, 0), NIGHT = new LightingColorFilter(0x575757, 0);
        private final Paint p = new Paint();
        private final Context ctx;
        Background(Context c) {
            ctx = c.getApplicationContext();
            Bitmap b = BitmapFactory.decodeResource(c.getResources(), R.drawable.bg_oem);
            p.setShader(new BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            p.setFilterBitmap(false);
        }
        @Override public void draw(Canvas c) {
            p.setColorFilter(DayNight.isDay(ctx) ? DAY : NIGHT);
            c.drawRect(getBounds(), p);
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }


    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Gradients depend only on height and colours, so build each one once and reuse it. */
    private static final java.util.HashMap<Long, Shader> SHADERS = new java.util.HashMap<>();
    static Shader vshader(float top, float bottom, int[] cols, float[] pos) {
        long k = ((long) Float.floatToIntBits(top) << 32) ^ (Float.floatToIntBits(bottom) & 0xFFFFFFFFL) ^ ((long) System.identityHashCode(cols) * 0x9E3779B97F4A7C15L);
        Shader s = SHADERS.get(k);
        if (s == null) {
            if (SHADERS.size() > 400) SHADERS.clear();
            s = new LinearGradient(0, top, 0, bottom, cols, pos, Shader.TileMode.CLAMP);
            SHADERS.put(k, s);
        }
        return s;
    }

    private static final RectF TMP = new RectF();

    /** Nissan-style bevelled plate. r = plate rect (shadow drawn below/right of it). */
    static void plate(Canvas c, RectF r, float rad, boolean sel, float u) {
        P.setShader(null); P.setStyle(Paint.Style.FILL); P.setColor(0xC0050505);
        TMP.set(r.left + 3 * u, r.top + 5 * u, r.right + 3 * u, r.bottom + 5 * u);
        c.drawRoundRect(TMP, rad, rad, P);
        P.setShader(vshader(r.top, r.bottom, sel ? SEL : DARK, sel ? SEL_POS : DARK_POS));
        c.drawRoundRect(r, rad, rad, P);
        P.setShader(null); P.setStyle(Paint.Style.STROKE); P.setStrokeWidth(Math.max(1, 2 * u));
        P.setColor(sel ? 0xFF7A5210 : 0xFF38383C);
        c.drawRoundRect(r, rad, rad, P);
        if (!sel) { // thin top highlight
            P.setColor(0x40FFFFFF); P.setStrokeWidth(Math.max(1, u));
            c.drawLine(r.left + rad, r.top + 1.5f * u, r.right - rad, r.top + 1.5f * u, P);
        }
        P.setStyle(Paint.Style.FILL);
    }

    static void orangeBar(Canvas c, RectF r, float u) {
        P.setShader(null); P.setColor(0xC0050505);
        TMP.set(r.left + 3 * u, r.top + 4 * u, r.right + 3 * u, r.bottom + 4 * u);
        c.drawRoundRect(TMP, 4 * u, 4 * u, P);
        P.setShader(vshader(r.top, r.bottom, app != null && DayNight.isDay(app) ? BAR_DAY : BAR, null));
        c.drawRoundRect(r, 4 * u, 4 * u, P);
        P.setShader(null);
        // thin amber edge, as on the Nissan bar
        P.setStyle(Paint.Style.STROKE); P.setStrokeWidth(Math.max(1, 2f * u)); P.setColor(0xFFD8962E);
        TMP.set(r.left + u, r.top + u, r.right - u, r.bottom - u);
        c.drawRoundRect(TMP, 4 * u, 4 * u, P);
        P.setStyle(Paint.Style.FILL);
    }

    static void immersive(Activity a) {
        a.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
}
