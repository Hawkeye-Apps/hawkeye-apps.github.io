package com.elgrand.menu;

import android.content.Context;
import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/** Big bevelled menu button. Turns orange when focused (remote/D-pad) or pressed (touch). */
class NButton extends View {
    static final int G_NONE = 0, G_PREV = 1, G_PLAY = 2, G_PAUSE = 3, G_NEXT = 4,
            G_UP = 5, G_DOWN = 6, G_UP2 = 7, G_DOWN2 = 8;
    // ---- grey "FM 一般情報" style ----
    boolean grey;            // light grey plate, yellow when selected
    String caption;          // small label at the left of a grey row (e.g. ARTIST)
    boolean box;             // preset-style check box at the left
    boolean boxOn;           // check box filled orange
    boolean centerText;      // centre the label (big grey buttons)
    float progress = -1;     // thin progress line along the bottom (0..1)
    String label = "";
    String value;            // settings rows: value box on the right
    Bitmap icon;
    int glyph = G_NONE;
    float textFrac = 0.41f, iconFrac = 0.72f;
    boolean centerIcon;      // icon-only small button
    float forceTs = 0;       // shared text size for a group of buttons (0 = own size)
    boolean matchHome;       // use the home buttons' text size (settings screens)
    boolean bar;             // hint-bar button (HIDDEN / RECENT...): centred text in the glyph colour
    boolean boldText;        // heavier lettering (Medium, stroked), e.g. the temperature button
    int fixedTint;           // custom icon tint override (0 = day/night glyph colour), e.g. dim Wi-Fi off
    static final float TALL = 1.15f;   // E51 spec: button and label text drawn 15% taller, same width

    /** The largest text size at which this label fits, for a button of size w x h. */
    float fitSize(int w, int h) {
        float u = Style.u(this), bh = h - 5 * u;
        float x = bh * 0.22f + (icon != null ? bh * iconFrac + bh * 0.2f : 0);
        float avail = (w - 3 * u) - bh * 0.25f - x;
        float ts = bh * textFrac; tp.setTextSize(ts);
        while (tp.measureText(label) > avail && ts > bh * 0.2f) { ts *= 0.97f; tp.setTextSize(ts); }
        return ts;
    }

    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF(), ir = new RectF();
    private final Path path = new Path();

    NButton(Context c) {
        super(c);
        setFocusable(true); setClickable(true);
        tp.setTypeface(Style.font(c));
        Style.smooth(tp);
        tp.setLetterSpacing(0.04f);
        tp.setTextScaleX(1f);   // no horizontal squeeze: it made letter widths uneven on the box
    }

    NButton label(String s) { label = s == null ? "" : s; invalidate(); return this; }
    NButton icon(Bitmap b) { icon = b; invalidate(); return this; }

    boolean sel() { return isPressed() || isFocused() || isSelected(); }

    @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }

    @Override protected void onDraw(Canvas c) {
        if (grey) { drawGrey(c); return; }
        float u = Style.u(this);
        boolean s = sel();
        r.set(0, 0, getWidth() - 3 * u, getHeight() - 5 * u);
        float bh = r.height();
        Style.plate(c, r, Math.min(10 * u, bh * 0.2f), s, u);
        int fg = s ? Style.TXT_DARK : Style.buttonGlyph(getContext());

        if (glyph != G_NONE) { drawGlyph(c, fg, bh); return; }

        float x = r.left + bh * 0.22f;
        if (icon != null) {
            float isz = bh * iconFrac;
            if (centerIcon) x = r.centerX() - isz / 2;
            ir.set(x, r.centerY() - isz / 2, x + isz, r.centerY() + isz / 2);
            if (Style.isPixel(icon)) {   // our own icons: enlarge without smoothing; glyph icons take the tint
                ip.setFilterBitmap(false);
                if (Style.isTinted(icon)) ip.setColorFilter(Style.tint(s ? Style.TXT_DARK : fixedTint != 0 ? fixedTint : Style.buttonGlyph(getContext())));
                c.drawBitmap(icon, null, ir, ip);
                ip.setColorFilter(null); ip.setFilterBitmap(true);
            } else c.drawBitmap(icon, null, ir, ip);   // third-party app icons: shown as they are
            x = ir.right + bh * 0.2f;
        }
        if (centerIcon || label.length() == 0) return;

        float right = r.right - bh * 0.25f;
        float vboxL = right;
        if (value != null) {
            float vw = Math.max(r.width() * 0.26f, 160 * u);
            vboxL = r.right - vw - bh * 0.18f;
            RectF vb = ir; vb.set(vboxL, r.top + bh * 0.16f, r.right - bh * 0.18f, r.bottom - bh * 0.16f);
            ip.setColor(0xFF0A0A0A); c.drawRect(vb, ip);
            ip.setStyle(Paint.Style.STROKE); ip.setStrokeWidth(Math.max(1, 1.5f * u)); ip.setColor(0xFF5A5A5E);
            c.drawRect(vb, ip); ip.setStyle(Paint.Style.FILL);
            tp.setShader(null); tp.setTextScaleX(1f); tp.setTextSize(vb.height() * 0.62f); tp.setColor(0xFFF2F2F2); tp.clearShadowLayer();
            CharSequence v = TextUtils.ellipsize(value, tp, vb.width() - 16 * u, TextUtils.TruncateAt.END);
            float tw = tp.measureText(v, 0, v.length());
            c.save(); c.scale(1, TALL, 0, vb.centerY());
            c.drawText(v, 0, v.length(), vb.centerX() - tw / 2, baseline(vb.centerY()), tp);
            c.restore();
            right = vboxL - 14 * u;
        }

        if (bar) { x = r.left + bh * 0.12f; right = r.right - bh * 0.12f; }
        float ts = bar ? bh * 0.48f : forceTs > 0 ? forceTs : (matchHome && Style.homeTs > 0) ? Style.homeTs : bh * textFrac, avail = right - x;
        tp.setLetterSpacing(bar ? 0.06f : 0.04f);
        tp.setTextSize(ts);
        if (boldText) { tp.setTypeface(Style.fontMed(getContext())); tp.setStyle(Paint.Style.FILL_AND_STROKE); tp.setStrokeWidth(1.2f * u); }
        float sx = 1f;
        if (bar) {   // v5.2: too wide -> narrower letters first (down to 78%), only then smaller; never cut short
            float w = tp.measureText(label);
            if (w > avail) { sx = Math.max(0.78f, avail / w); if (w * sx > avail) { ts *= avail / (w * sx); tp.setTextSize(ts); } }
        } else for (int i = 0; i < 4 && tp.measureText(label) > avail; i++) { ts *= 0.94f; tp.setTextSize(ts); }   // up to 4 steps, then "…"
        tp.setColor(fg);
        CharSequence t = bar ? label : TextUtils.ellipsize(label, tp, avail, TextUtils.TruncateAt.END);
        if (bar) x = r.centerX() - tp.measureText(t, 0, t.length()) / 2;
        float by = baseline(r.centerY());
        if (s) { tp.setShader(null); tp.clearShadowLayer(); }
        else if (bar) { tp.setShader(null); tp.setColor(Style.buttonGlyph(getContext())); tp.setShadowLayer(1.2f * u, 1.5f * u, 1.5f * u, 0xE0000000); }
        else { Style.buttonText(tp, r.centerY(), getContext()); tp.setShadowLayer(1.2f * u, 1.5f * u, 1.5f * u, 0xE0000000); }
        c.save(); c.scale(sx, TALL, r.centerX(), r.centerY());   // tall lettering about the centre line (and narrower if needed)
        c.drawText(t, 0, t.length(), x, by, tp);
        c.restore();
        tp.setShader(null);
        if (boldText) { tp.setTypeface(Style.font(getContext())); tp.setStyle(Paint.Style.FILL); tp.setStrokeWidth(0); }
    }

    private static final int[] G_SEL = {0xFFFFF8A8, 0xFFF4E76C, 0xFFD8C43A}, G_OFF = {0xFFF4F4F4, 0xFFDDDDDD, 0xFFB4B4B4};

    private void drawGrey(Canvas c) {
        float u = Style.u(this);
        boolean s = sel();
        r.set(1.5f * u, 1.5f * u, getWidth() - 1.5f * u, getHeight() - 1.5f * u);
        float h = r.height();
        ip.setStyle(Paint.Style.FILL);
        ip.setShader(Style.vshader(r.top, r.bottom, s ? G_SEL : G_OFF, null));
        c.drawRect(r, ip);
        ip.setShader(null);
        ip.setStyle(Paint.Style.STROKE); ip.setStrokeWidth(Math.max(1, 2.5f * u)); ip.setColor(0xFF242424);
        c.drawRect(r, ip);
        ip.setStrokeWidth(Math.max(1, 1.2f * u)); ip.setColor(0xCCFFFFFF);
        c.drawLine(r.left + 3 * u, r.top + 3 * u, r.right - 3 * u, r.top + 3 * u, ip);
        c.drawLine(r.left + 3 * u, r.top + 3 * u, r.left + 3 * u, r.bottom - 3 * u, ip);
        ip.setStyle(Paint.Style.FILL);
        int fg = 0xFF242424;

        if (glyph >= G_UP) {   // chevrons, like the 選局 buttons
            ip.setStyle(Paint.Style.STROKE); ip.setStrokeWidth(4.5f * u); ip.setStrokeJoin(Paint.Join.MITER); ip.setColor(fg);
            float cx = r.centerX(), cy = r.centerY(), w = Math.min(r.width(), h) * 0.26f, d = w * 0.55f;
            boolean up = glyph == G_UP || glyph == G_UP2, two = glyph == G_UP2 || glyph == G_DOWN2;
            float sg = up ? -1 : 1;
            int n = two ? 2 : 1;
            for (int i = 0; i < n; i++) {
                float oy = cy + (two ? (i - 0.5f) * d * 1.1f : 0);
                path.reset();
                path.moveTo(cx - w, oy - sg * d / 2); path.lineTo(cx, oy + sg * d / 2); path.lineTo(cx + w, oy - sg * d / 2);
                c.drawPath(path, ip);
            }
            ip.setStyle(Paint.Style.FILL);
            return;
        }

        float x = r.left + 14 * u;
        if (box) {
            float sq = h * 0.36f, top = r.centerY() - sq / 2;
            ip.setColor(boxOn ? 0xFFF08A3C : 0xFFF8F8F8); c.drawRect(x, top, x + sq, top + sq, ip);
            ip.setStyle(Paint.Style.STROKE); ip.setStrokeWidth(Math.max(1, 1.8f * u)); ip.setColor(0xFF6A6A6A);
            c.drawRect(x, top, x + sq, top + sq, ip); ip.setStyle(Paint.Style.FILL);
            x += sq + 16 * u;
        }
        tp.clearShadowLayer(); tp.setShader(null); tp.setTextScaleX(1f);
        if (caption != null) {
            tp.setTypeface(Style.font(getContext())); tp.setTextSize(h * 0.26f); tp.setColor(0xFF5E5E5E);
            c.drawText(caption, x, baseline(r.centerY()), tp);
            x += 118 * u;
        }
        float right = r.right - 14 * u;
        float gw = 0;
        if (centerText && (glyph == G_PLAY || glyph == G_PAUSE)) gw = h * 0.42f;
        tp.setTypeface(Style.font(getContext()));
        tp.setLetterSpacing(0.06f);
        float ts = h * textFrac; tp.setTextSize(ts);
        float avail = right - x - gw;
        while (tp.measureText(label) > avail && ts > h * 0.22f) { ts *= 0.94f; tp.setTextSize(ts); }
        CharSequence t = TextUtils.ellipsize(label, tp, avail, TextUtils.TruncateAt.END);
        float tw = tp.measureText(t, 0, t.length());
        float tx = centerText ? r.centerX() - (tw + gw) / 2 + gw : x;
        if (gw > 0) {   // play / pause symbol before the text
            ip.setColor(fg);
            float gx = tx - gw * 0.9f, cy = r.centerY(), s2 = gw * 0.32f;
            if (glyph == G_PAUSE) { c.drawRect(gx, cy - s2, gx + s2 * 0.6f, cy + s2, ip); c.drawRect(gx + s2, cy - s2, gx + s2 * 1.6f, cy + s2, ip); }
            else { path.reset(); path.moveTo(gx, cy - s2); path.lineTo(gx, cy + s2); path.lineTo(gx + s2 * 1.6f, cy); path.close(); c.drawPath(path, ip); }
        }
        tp.setColor(fg);
        c.drawText(t, 0, t.length(), tx, baseline(r.centerY()), tp);
        tp.setLetterSpacing(0.04f);
        if (progress >= 0) {
            float py = r.bottom - 9 * u, x0 = r.left + 10 * u, x1 = r.right - 10 * u;
            ip.setColor(0xFF8C8C8C); c.drawRect(x0, py, x1, py + 4 * u, ip);
            ip.setColor(0xFFF08A3C); c.drawRect(x0, py, x0 + (x1 - x0) * Math.min(1, progress), py + 4 * u, ip);
        }
    }

    private float baseline(float cy) {
        Paint.FontMetrics fm = tp.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2;
    }

    private void drawGlyph(Canvas c, int col, float bh) {
        ip.setColor(col); ip.setStyle(Paint.Style.FILL);
        float cx = r.centerX(), cy = r.centerY(), s = bh * 0.22f;
        if (glyph == G_PAUSE) {
            c.drawRect(cx - s * 0.9f, cy - s, cx - s * 0.3f, cy + s, ip);
            c.drawRect(cx + s * 0.3f, cy - s, cx + s * 0.9f, cy + s, ip);
            return;
        }
        if (glyph == G_PLAY) {
            path.reset(); path.moveTo(cx - s * 0.7f, cy - s); path.lineTo(cx - s * 0.7f, cy + s); path.lineTo(cx + s, cy); path.close();
            c.drawPath(path, ip); return;
        }
        float sg = glyph == G_PREV ? -1 : 1;
        for (float o : new float[]{-0.5f, 0.5f}) {
            float bx = cx + sg * o * s * 1.6f;
            path.reset();
            path.moveTo(bx - sg * s * 0.8f, cy - s); path.lineTo(bx - sg * s * 0.8f, cy + s); path.lineTo(bx + sg * s * 0.8f, cy); path.close();
            c.drawPath(path, ip);
        }
    }
}
