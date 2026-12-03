package com.elgrand.menu;

import android.content.Context;
import android.graphics.*;
import android.text.format.DateFormat;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Orange title with the five ruled lines, plus the clock on the right. */
class HeaderView extends View {
    String title;
    boolean clock;
    float titleU = 70f;   // ~12% bigger than the original 62
    static final float CY = 42f, RULE_GAP = 13.5f;   // v4.8: title centre 42u (gap to the top edge halved); Japanese: Style.jp (narrow, packed)
    String jp;             // optional Japanese title shown after the English one
    private final Paint jpP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG), lp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final SimpleDateFormat F24 = new SimpleDateFormat("HH:mm", Locale.getDefault()), F12 = new SimpleDateFormat("h:mm", Locale.getDefault());
    private static final Date NOW = new Date();
    private Boolean wasDay;
    private long lastMinute = -1;
    private final Runnable tick = new Runnable() { public void run() {
        long now = System.currentTimeMillis(), minute = now / 60000;
        if (clock && minute != lastMinute) { lastMinute = minute; invalidate(); }   // redraw only when the clock changes
        boolean d = DayNight.isDay(getContext());          // day <-> night: redraw the whole screen once
        if (wasDay != null && wasDay != d) DayNight.redrawAll(getRootView());
        wasDay = d;
        postDelayed(this, 60000 - now % 60000 + 50);       // wake just after the next minute
    } };

    HeaderView(Context c, String title, boolean clock) {
        super(c);
        this.title = title; this.clock = clock;
        tp.setTypeface(Style.fontMed(c));
        Style.smooth(tp); Style.smooth(jpP);
        tp.setLetterSpacing(0.03f);
        lp.setColor(Style.RULE);
    }

    // the tick runs on every screen (day / night switch); only the home screen shows the clock
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); lastMinute = -1; post(tick); }
    /** Refresh the clock as soon as the screen comes back into view. */
    @Override protected void onWindowVisibilityChanged(int vis) {
        super.onWindowVisibilityChanged(vis);
        if (vis == VISIBLE) { lastMinute = -1; removeCallbacks(tick); post(tick); }
    }

    @Override protected void onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas c) {
        float u = Style.u(this);
        float mx = getPaddingLeft(), right = getWidth() - getPaddingRight();
        float k = Math.min(1f, titleU / 62f);   // keep the header height for the larger title
        tp.setColor(Style.ORANGE);
        Style.headerShadow(tp, u);
        float cy = CY * u * k;   // sits higher, like the OEM banner (~5 mm from the top edge)
        tp.setTextSize(titleU * u);
        float base = mid(cy);
        Style.headerText(tp, cy, getContext());
        c.drawText(title, mx, base, tp);
        float x = mx + tp.measureText(title);
        tp.setShader(null);
        if (jp != null && jp.length() > 0) {
            x += 26 * u;
            jpP.setTypeface(Style.fontMed(getContext()));   // M+ includes the Japanese, so it matches
            jpP.setTextSize(titleU * u);
            Style.headerShadow(jpP, u);
            Style.headerText(jpP, cy, getContext());
            jpP.setStyle(Paint.Style.FILL_AND_STROKE); jpP.setStrokeWidth(1.4f * u);   // heavier strokes: blockier
            float jw = Style.jp(c, jp, x, base, jpP);       // narrow, packed tight; height unchanged
            jpP.setStyle(Paint.Style.FILL); jpP.setStrokeWidth(0);
            x += jw;
            jpP.setShader(null);
        }
        float lx0 = x + 22 * u, lx1 = right;

        if (clock) {
            NOW.setTime(System.currentTimeMillis());   // formatters made once (the clock redraws once a minute)
            String t = (Prefs.b(getContext(), Prefs.CLOCK24, DateFormat.is24HourFormat(getContext())) ? F24 : F12).format(NOW);
            tp.setTextSize(69 * u); float tw = tp.measureText(t);   // clock
            Style.headerText(tp, cy, getContext());
            tp.setStyle(Paint.Style.FILL_AND_STROKE); tp.setStrokeWidth(1.8f * u);   // bolder clock
            c.drawText(t, right - tw, mid(cy), tp);
            tp.setStyle(Paint.Style.FILL); tp.setStrokeWidth(0);
            tp.setShader(null);
            lx1 = right - tw - 28 * u;
        }
        lp.setColor(Style.headerRule(getContext()));
        lp.setStrokeWidth(Math.max(1, 2 * u));
        float ly = cy - 2 * RULE_GAP * u * k;            // five lines centred on the title
        for (int i = 0; i < 5; i++) {
            float y = ly + i * RULE_GAP * u * k;
            if (lx1 > lx0) c.drawLine(lx0, y, lx1, y, lp);
        }
        tp.setShader(null);
    }

    private float mid(float cy) {
        Paint.FontMetrics fm = tp.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2;
    }
}
