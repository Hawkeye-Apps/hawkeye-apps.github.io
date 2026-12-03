package com.elgrand.menu;

import android.content.Context;
import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/** Light-amber read-out box, as on the E51 燃費情報 / ドライブ情報 screens: label on the left, value after it. */
class InfoBox extends View {
    String label = "", value = "";
    
    private final TextPaint lp = new TextPaint(Paint.ANTI_ALIAS_FLAG), vp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    static final int[] FILL = {0xFFFFE6B4, 0xFFFFD08A, 0xFFF4B064};

    InfoBox(Context c, String label) {
        super(c);
        this.label = label;
        lp.setTypeface(Style.font(c)); vp.setTypeface(Style.fontMed(c));
        Style.smooth(lp); Style.smooth(vp);
        lp.setColor(Style.TXT_DARK); vp.setColor(0xFF1A1006);
    }

    void set(String v) { v = v == null ? "" : v; if (!v.equals(value)) { value = v; invalidate(); } }

    @Override protected void onDraw(Canvas c) {
        float u = Style.u(this);
        r.set(0, 0, getWidth() - 3 * u, getHeight() - 4 * u);
        p.setShader(null); p.setColor(0xC0050505);
        c.drawRect(r.left + 3 * u, r.top + 4 * u, r.right + 3 * u, r.bottom + 4 * u, p);
        p.setShader(Style.vshader(r.top, r.bottom, FILL, null));
        c.drawRect(r, p);
        p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, 1.5f * u)); p.setColor(0xFF9A6A3A);
        c.drawRect(r, p); p.setStyle(Paint.Style.FILL);
        float h = r.height(), pad = 18 * u;
        lp.setTextSize(h * 0.44f);
        lp.setTypeface(Style.fontMed(getContext())); lp.setStyle(Paint.Style.FILL_AND_STROKE); lp.setStrokeWidth(1.1f * u);   // bold labels
        c.drawText(label, pad, mid(lp, r.centerY()), lp);
        float x = pad + 190 * u, avail = r.right - pad - x;   // text column back where it was in v4.7 (190u after the label start)
        vp.setStyle(Paint.Style.FILL_AND_STROKE); vp.setStrokeWidth(0.9f * u);   // bolder values (composite video)
        float ts = h * 0.567f; vp.setTextSize(ts);   // v4.8: 10% smaller than v4.7 (0.63)
        while (vp.measureText(value) > avail && ts > h * 0.38f) { ts *= 0.94f; vp.setTextSize(ts); }
        CharSequence t = TextUtils.ellipsize(value, vp, avail, TextUtils.TruncateAt.END);
        c.drawText(t, 0, t.length(), x, mid(vp, r.centerY()), vp);
    }

    static float mid(Paint p, float cy) { Paint.FontMetrics fm = p.getFontMetrics(); return cy - (fm.ascent + fm.descent) / 2; }
}
