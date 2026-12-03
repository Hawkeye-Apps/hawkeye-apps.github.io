package com.elgrand.menu;

import android.content.Context;
import android.graphics.*;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.View.OnFocusChangeListener;
import android.widget.TextView;

/** The yellow strip along the bottom.
 *  Starts with the screen's Japanese name and a divider (v4.8), then the text.
 *  Home: today's date and the weather (tap: Weather page), then the MEDIA (music note) and Wi-Fi buttons.
 *  Other screens: hint text, optional storage read-out, action buttons and a back button at the right end. */
class InfoBar extends ViewGroup {
    final NButton wifi, music, cog, saver;   // v5.8: saver = start the screensaver now (left of the music note)   // v5.6: cog (Settings) at the far right of the home bar, white glyph   // home only. music: opens the Media screen (v5.5: temperature button removed - the bar text opens Weather)
    NButton action, action2, back, side;   // side: square icon button left of back (e.g. Settings ABOUT)
    final TextView text;
    final boolean controls;
    String jp;                 // Japanese at the start of the bar (e.g. アプリ)
    String[] storage;          // two short lines (Apps: free space), or null
    private final RectF r = new RectF(), fr = new RectF();
    private final Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG), jpP = new Paint(Paint.ANTI_ALIAS_FLAG), sp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float jpW, divX = -1, stX = -1, stDiv = -1;   // laid out in onLayout, drawn in onDraw

    InfoBar(Context c, boolean controls) {
        super(c);
        this.controls = controls;
        setWillNotDraw(false);
        text = new TextView(c);
        text.setTypeface(Style.fontMed(c)); text.setTextColor(Style.TXT_DARK);
        Style.smooth(text.getPaint());
        text.getPaint().setStyle(android.graphics.Paint.Style.FILL_AND_STROKE);   // bolder: easier to read over composite video
        text.setSingleLine(true); text.setEllipsize(TextUtils.TruncateAt.END);
        text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        addView(text);
        jpP.setTypeface(Style.fontMed(c)); jpP.setColor(Style.TXT_DARK); jpP.setStyle(Paint.Style.FILL_AND_STROKE); Style.smooth(jpP);
        sp.setTypeface(Style.fontMed(c)); sp.setColor(Style.TXT_DARK); sp.setStyle(Paint.Style.FILL_AND_STROKE); Style.smooth(sp);
        if (controls) {
            // reachable with the remote: focus draws a dark frame round the song text
            text.setFocusable(true);
            text.setOnFocusChangeListener(new OnFocusChangeListener() { public void onFocusChange(android.view.View v, boolean f) { invalidate(); } });
            music = new NButton(c); music.icon = Style.pixel(c, R.drawable.ic_note); music.centerIcon = true; music.iconFrac = 0.72f;
            wifi = new NButton(c); wifi.icon = Style.pixel(c, R.drawable.ic_wifi_off); wifi.fixedTint = 0xFF6E6E72; wifi.centerIcon = true; wifi.iconFrac = 0.72f;
            cog = new NButton(c); cog.icon = Style.pixel(c, R.drawable.ic_gear); cog.fixedTint = 0xFFFFFFFF; cog.centerIcon = true; cog.iconFrac = 0.72f;
            saver = new NButton(c); saver.icon = Style.pixel(c, R.drawable.ic_saver); saver.centerIcon = true; saver.iconFrac = 0.72f;
            addView(saver); addView(music); addView(wifi); addView(cog);
        } else {
            wifi = music = cog = saver = null;
            // v4.8: every yellow bar except the home screen's ends with a back button
            if (c instanceof android.app.Activity) {
                final android.app.Activity a = (android.app.Activity) c;
                setBack(new android.view.View.OnClickListener() { public void onClick(android.view.View v) { a.onBackPressed(); } });
            }
        }
    }

    void setText(CharSequence s) { text.setText(s); }
    void setJp(String s) { jp = s; requestLayout(); invalidate(); }
    void setStorage(String[] s) {
        boolean relayout = (s == null) != (storage == null) || s != null && (!s[0].equals(storage[0]) || !s[1].equals(storage[1]));
        storage = s; if (relayout) requestLayout(); invalidate();
    }

    /** Square back button at the far right, the same size as the Wi-Fi button. */
    NButton setBack(android.view.View.OnClickListener l) {
        if (back == null) {
            back = new NButton(getContext()); back.icon = Style.pixel(getContext(), R.drawable.ic_back); back.centerIcon = true; back.iconFrac = 0.72f;
            addView(back);
        }
        back.setOnClickListener(l); requestLayout();
        return back;
    }

    /** Square button with an untinted plate icon, just left of the back button (same size). */
    NButton setSide(android.graphics.Bitmap icon, android.view.View.OnClickListener l) {
        if (side == null) { side = new NButton(getContext()); side.centerIcon = true; side.iconFrac = 0.74f; addView(side); }
        side.icon = icon; side.setOnClickListener(l); requestLayout(); side.invalidate();
        return side;
    }

    /** Adds a second labelled button, left of the first (e.g. RECENT next to HIDDEN). */
    NButton setAction2(String label) {
        if (action2 == null) { action2 = new NButton(getContext()); action2.bar = true; addView(action2); }
        action2.label(label);
        requestLayout();
        return action2;
    }

    /** Adds a labelled button at the right-hand end (e.g. HIDDEN APPS). */
    NButton setAction(String label) {
        if (action == null) { action = new NButton(getContext()); action.bar = true; addView(action); }
        action.label(label);
        requestLayout();
        return action;
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        setMeasuredDimension(w, h);
        float u = Style.u(getContext());
        text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 42 * u);
        text.getPaint().setStrokeWidth(0.9f * u);
        for (int i = 0; i < getChildCount(); i++)
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST));
    }

    @Override protected void onLayout(boolean ch, int l, int t, int rr, int b) {
        float u = Style.u(getContext());
        int w = rr - l, h = b - t;
        int barB = (int) (h - 4 * u);                                   // bar body (shadow below)
        // bar buttons: at most 80u tall, centred in the bar, 8u apart, 12u from the right end
        int bh = Math.min(barB - (int) (20 * u), (int) (80 * u)), top = (barB - bh) / 2, gap = (int) (8 * u);
        int x = (int) (28 * u), right = (int) (w - 3 * u) - (int) (12 * u);
        if (back != null && back.getVisibility() != GONE) { back.layout(right - bh, top, right, top + bh); right -= bh + gap + (int) (4 * u); }
        if (side != null && side.getVisibility() != GONE) { side.layout(right - bh, top, right, top + bh); right -= bh + gap; }
        if (controls) {
            cog.layout(right - bh, top, right, top + bh); right -= bh + gap;
            wifi.layout(right - bh, top, right, top + bh); right -= bh + gap;
            music.layout(right - bh, top, right, top + bh); right -= bh + gap;   // same size as Wi-Fi
            saver.layout(right - bh, top, right, top + bh); right -= bh + gap;
            right -= (int) (12 * u);
        }
        int aw = (int) ((storage != null ? 150 : 200) * u);              // narrower when the storage read-out needs the room
        boolean any = false;
        for (NButton bt : new NButton[]{action, action2}) {
            if (bt == null || bt.getVisibility() == GONE) continue;
            bt.layout(right - aw, top, right, top + bh);
            right -= aw + gap; any = true;
        }
        if (any) right -= (int) (12 * u);
        if (storage != null) {                                           // two-line read-out, then a divider, left of the buttons
            sp.setTextSize(26 * u);
            float sw = Math.max(sp.measureText(storage[0]), sp.measureText(storage[1])) + 2 * u;
            right -= (int) (12 * u);
            stX = right - sw; right -= (int) (sw + 14 * u); stDiv = right + 8 * u; right -= (int) (8 * u);
        } else stX = stDiv = -1;
        if (jp != null && jp.length() > 0) {                             // Japanese name and a divider at the start
            jpP.setTextSize(42 * u);
            jpW = Style.jp(null, jp, 0, 0, jpP);
            divX = x + jpW + 20 * u; x = (int) (divX + 22 * u);
        } else divX = -1;
        text.measure(MeasureSpec.makeMeasureSpec(Math.max(0, right - x), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(barB, MeasureSpec.EXACTLY));
        text.layout(x, 0, right, barB);
    }

    @Override protected void onDraw(Canvas c) {
        float u = Style.u(getContext());
        r.set(0, 0, getWidth() - 3 * u, getHeight() - 4 * u);
        Style.orangeBar(c, r, u);
        float cy = r.centerY();
        fp.setStyle(Paint.Style.STROKE); fp.setStrokeWidth(3 * u); fp.setColor(0xFF96621E);
        if (divX >= 0) {
            jpP.setTextSize(42 * u); jpP.setStrokeWidth(1.2f * u);
            Paint.FontMetrics fm = jpP.getFontMetrics();
            Style.jp(c, jp, 28 * u, cy - (fm.ascent + fm.descent) / 2, jpP);
            c.drawLine(divX, 30 * u, divX, r.bottom - 30 * u, fp);
        }
        if (stX >= 0) {
            sp.setTextSize(26 * u); sp.setStrokeWidth(1.1f * u);
            Paint.FontMetrics fm = sp.getFontMetrics(); float lh = 26 * u * 1.25f, off = -(fm.ascent + fm.descent) / 2;
            c.drawText(storage[0], stX, cy - lh / 2 + off, sp);
            c.drawText(storage[1], stX, cy + lh / 2 + off, sp);
            c.drawLine(stDiv, 30 * u, stDiv, r.bottom - 30 * u, fp);
        }
        if (text.isFocused() || text.isPressed()) {
            fp.setColor(0xFF3A2410);
            fr.set(text.getLeft() - 8 * u, 7 * u, text.getRight(), r.bottom - 7 * u);
            c.drawRoundRect(fr, 6 * u, 6 * u, fp);
        }
    }
}
