package com.elgrand.obd;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** E51 OBD Reader screens (E51 Elgrand Apps Spec): DASH, TRENDS, FUELLING, IDLE, ALL DATA, CONNECTION + pop-ups. */
final class ObdView extends View {

    interface Host {
        void onButton(int id);                 // bar buttons (B_*)
        void onItem(int popup, int index);     // pop-up rows
        void onPage(int page);                 // page changed
        void onTrend(int slot);                // TRENDS: a graph tapped
        void onGauge(int slot);                // GAUGES: a gauge tapped
        void onIdle(int index);                // IDLE: 0 learn, 1 adjust, 2 A/C test, 3 mark
        void onTrip(int tab);                  // TRIP: a tab tapped
    }

    static final int P_DASH = 0, P_TRIP = 1, P_DASH2 = 2, P_GAUGES = 3, P_TRENDS = 4, P_FUEL = 5, P_IDLE = 6, P_SWITCH = 7, P_DATA = 8, P_CONN = 9, P_SNOW = 10;   // SNOW is hidden: it opens with the Snow switch (or Settings)
    static final String[] PAGE_TITLE = {"DASH", "TRIP", "DASH", "GAUGES", "TRENDS", "FUELLING", "IDLE", "SWITCHES", "ALL DATA", "CONNECTION", "SNOW"};
    static final String[] PAGE_JP = {"メーター", "走行", "メーター", "ゲージ", "グラフ", "燃料", "アイドル", "スイッチ", "データ", "接続", "雪道"};
    static final int B_PAGES = 2, B_COG = 3, B_BACK = 4, B_LOG = 5, B_UP = 6, B_DOWN = 7, B_RESET = 8, B_LED = 9, B_EXIT = 10, B_HOME = 11, B_GAUGES = 12, B_TRIP = 13, B_CANCEL = 14, B_DEMO = 15;
    static final int POP_NONE = 0, POP_PICK = 1, POP_SETTINGS = 2, POP_DISPLAY = 3, POP_PAGES = 4, POP_CHOOSE = 5, POP_IAVL = 6, POP_BT = 7, POP_BTCHECK = 8;

    static final class Item {
        final String label, sub, right; final boolean gold;
        Item(String label, String sub, String right, boolean gold) { this.label = label; this.sub = sub; this.right = right; this.gold = gold; }
    }

    private final Host host;

    // ---- model (set by the activity on the UI thread)
    int page = P_DASH;
    final String[] stepText = {"Tap the red light", "", "", ""};
    final int[] stepState = new int[4];
    String backTo = "";
    boolean running;
    String barText = "Not connected · Tap the red light";
    int seen;                    // 1: the dongle's Wi-Fi is in the scan list (blue light), 0: not seen (red)
    String seenText = "";
    String tableName = "";
    Param[] table = new Param[0];
    Economy econ;
    final List<String[]> info = new ArrayList<>();      // CONNECTION page: label / value
    String[][] slots = {{"1201"}, {"1123", "1124"}, {"1118", "1119"}, {"110A"}};
    Switches.Sw[] switches = Switches.petrol();
    Param[] switchBytes = Switches.bytes(switches);
    private final int[] swLast = new int[64];
    private final long[] swChanged = new long[64];
    String[] gaugeIds = {"1201", "1209", "1101", "1103", "110A", "1206", "1106", "120F", "1117"};
    int tripTab;                                        // TRIP page: Trips.THIS … Trips.MONTH
    private long resetArmed;                            // RESET tapped once; a second tap within 3 s resets
    private final RectF[] tabRects = new RectF[Trips.N];
    private final RectF rHero = new RectF();
    private final RectF rPopUp = new RectF(), rPopDown = new RectF();
    private float popRowStep = 1; private int popVisible = 4, pressedPopArrow = -1;
    String iavlSub = "IAVL · tap to run", acSub = "Watch idle with A/C load", markSub = "Note a rough moment in the log";

    int popup = POP_NONE;
    String popTitle = "", popJp = "", popFooter = "";
    final List<Item> items = new ArrayList<>();
    private float popScroll;

    // ---- layout
    private float u, W, H, xm;
    private final RectF rBar = new RectF(), rWell = new RectF(), rPanel = new RectF(), rList = new RectF(), tmp = new RectF(), oval = new RectF();
    private final List<RectF> itemRects = new ArrayList<>();
    private final RectF[] btnRect = new RectF[10];
    private final int[] btnId = new int[10];
    private int btnCount;
    private final RectF[] strips = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final RectF[] idleRects = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final RectF[] gaugeRects = new RectF[9];
    private float scroll, maxScroll, maxPopScroll;

    private final Paint pHead, pJp, pClock, pSmall, pLabel, pVal, pUnit, pBar, pBtn, pRule, pFill, pEdge, pLine;
    private final Path path = new Path();
    private final SimpleDateFormat clockFmt = new SimpleDateFormat("HH:mm", Locale.UK);
    private String clock = "";
    private final long[] ht = new long[Param.HIST];
    private final float[] hv = new float[Param.HIST], hv2 = new float[Param.HIST];

    ObdView(Context c, Host host) {
        super(c);
        this.host = host;
        for (int i = 0; i < btnRect.length; i++) btnRect[i] = new RectF();
        for (int i = 0; i < gaugeRects.length; i++) gaugeRects[i] = new RectF();
        for (int i = 0; i < tabRects.length; i++) tabRects[i] = new RectF();
        java.util.Arrays.fill(swLast, -2);
        pHead = Theme.text(Theme.med, 10); pJp = Theme.text(Theme.med, 10); pClock = Theme.text(Theme.med, 10);
        pSmall = Theme.text(Theme.med, 10); pLabel = Theme.text(Theme.reg, 10); pVal = Theme.text(Theme.med, 10);
        pUnit = Theme.text(Theme.reg, 10); pBar = Theme.text(Theme.med, 10); pBtn = Theme.text(Theme.reg, 10);
        pRule = new Paint(); pFill = new Paint(Paint.ANTI_ALIAS_FLAG); pEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
        pLine = new Paint(Paint.ANTI_ALIAS_FLAG); pLine.setStyle(Paint.Style.STROKE); pLine.setStrokeJoin(Paint.Join.ROUND); pLine.setStrokeCap(Paint.Cap.ROUND);
        tick.run();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            boolean n = Theme.computeNight();
            String c = clockFmt.format(new Date());
            if (n != Theme.night || !c.equals(clock)) { Theme.night = n; clock = c; invalidate(); }
            long now = System.currentTimeMillis();
            postDelayed(this, 60000 - now % 60000 + 50);
        }
    };

    void refreshClock() { removeCallbacks(tick); tick.run(); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        W = w; H = h;
        u = Math.min(h / 720f, w / 1100f);
        Theme.u = u;
        xm = w * .055f;
        Theme.clearCache();
    }

    void setPage(int p) {
        if (p < 0 || p > P_SNOW || p == page) return;
        if (p == P_SNOW) snowReturn = page; else demo = false;
        page = p; scroll = 0;
        host.onPage(p);
        removeCallbacks(tripTick);
        if (p == P_TRIP) postDelayed(tripTick, 1000);
        removeCallbacks(snowTick);
        if (p == P_SNOW) post(snowTick);
        invalidate();
    }

    /** The TRIP page updates once a second, connected or not. */
    private final Runnable tripTick = new Runnable() {
        @Override public void run() { if (page == P_TRIP) { invalidate(); postDelayed(this, 1000); } }
    };

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (page == P_TRIP) { removeCallbacks(tripTick); postDelayed(tripTick, 1000); } if (page == P_SNOW) { removeCallbacks(snowTick); post(snowTick); } }
    @Override protected void onDetachedFromWindow() { removeCallbacks(tripTick); removeCallbacks(snowTick); super.onDetachedFromWindow(); }

    // ================================================================= drawing

    @Override protected void onDraw(Canvas c) {
        Theme.background(c, (int) W, (int) H);
        header(c, PAGE_TITLE[page], PAGE_JP[page], page <= P_GAUGES || page == P_IDLE || page == P_SNOW);
        float top = 116 * u, bot = 556 * u;
        switch (page) {
            case P_DASH: dash1(c, top, bot); break;
            case P_DASH2: dash2(c, top, bot); break;
            case P_TRIP: tripPage(c, top, bot); break;
            case P_GAUGES: gauges(c, top, bot); break;
            case P_SWITCH: rWell.set(xm, top, W - xm, bot); switchesPage(c, rWell); break;
            case P_TRENDS: trends(c, top, bot); break;
            case P_FUEL: fuelling(c, top, bot); break;
            case P_IDLE: idle(c, top, bot); break;
            case P_DATA: rWell.set(xm, top, W - xm, bot); data(c, rWell); break;
            case P_SNOW: snowPage(c, top, bot); break;
            default: connectionPage(c, top, bot); break;
        }
        hintBar(c);
        if (popup != POP_NONE) popup(c);
    }

    private void header(Canvas c, String title, String jp, boolean showClock) {
        float cy = 42 * u;
        pHead.setTextSize(70 * u); Theme.grad(pHead, cy, Theme.top(), Theme.bot()); Theme.headerShadow(pHead);
        pHead.setLetterSpacing(.03f);
        c.drawText(title, xm, Theme.base(pHead, cy), pHead);
        float x = xm + pHead.measureText(title) + 26 * u;
        pJp.setTextSize(70 * u); Theme.grad(pJp, cy, Theme.top(), Theme.bot()); Theme.headerShadow(pJp);
        pJp.setStyle(Paint.Style.FILL_AND_STROKE); pJp.setStrokeWidth(1.4f * u);
        x += Theme.jp(c, jp, x, cy, pJp);
        float xr = W - xm;
        if (showClock) {
            pClock.setTextSize(69 * u); Theme.grad(pClock, cy, Theme.top(), Theme.bot()); Theme.headerShadow(pClock);
            pClock.setStyle(Paint.Style.FILL_AND_STROKE); pClock.setStrokeWidth(1.8f * u);
            pClock.setTextAlign(Paint.Align.RIGHT);
            c.drawText(clock, W - xm, Theme.base(pClock, cy), pClock);
            xr = W - xm - pClock.measureText(clock) - 28 * u;
        }
        pRule.setColor(Theme.rule()); pRule.setStrokeWidth(Math.max(1, 2 * u));
        for (int i = 0; i < 5; i++) {
            float y = cy - 27 * u + i * 13.5f * u;
            c.drawLine(x + 22 * u, y, xr, y, pRule);
        }
    }

    // ---------------------------------------------------------------- values

    Param find(String id) {
        for (Param p : table) if (p.id.equals(id)) return p;
        return null;
    }

    private static boolean isSpeed(String id) { return id.equals("121A") || id.equals("1102"); }

    /** Value as shown: speeds in mph (with the GPS-learnt correction), everything else in ECU units. */
    static float shown(Param p) { return isSpeed(p.id) ? Units.speed(p.value * TripFeed.speedFactor) : p.value; }

    static String shownUnit(Param p) { return isSpeed(p.id) ? Units.speedUnit() : p.unit; }

    private boolean fresh(Param p) { return p != null && p.reads > 0 && p.state == Param.OK; }

    private Param rpm() { return find("1201"); }

    private boolean engineStopped() { Param r = rpm(); return fresh(r) && r.value < 1; }

    // ---------------------------------------------------------------- DASH

    private static final int RED = 0xFFE0402E, BLUE = 0xFF5AA8F0, AMBERZ = 0xFFF0A030;
    // Cluster look (from an E51 speedo photo) — yellow day and night
    static final int OEM_TOP = 0xFFFFE85A, OEM_BOT = 0xFFF2B60C, OEM_NEEDLE = 0xFFFF2A16;
    // 燃費情報 bar-stack look (from the OEM screen photo)
    static final int BAR_LIT = 0xFFD8A01C, BAR_LIT_HI = 0xFFF4C440, BAR_OFF = 0xFF2E2208, BAR_OFF_EDGE = 0xFF5A4214;

    private RectF cell(int i, float top, float bot) {
        float gap = 16 * u, cw = (W - 2 * xm - 2 * gap) / 3;
        return new RectF(xm + i * (cw + gap), top, xm + i * (cw + gap) + cw, bot);
    }

    private Param speed() { Param p = find("121A"); return fresh(p) ? p : find("1102"); }

    private void dash1(Canvas c, float top, float bot) {
        Param s = speed(), r = rpm(), w = find("1101");
        boolean fs = fresh(s), fr = fresh(r), fw = fresh(w);
        if (Units.metric) oemDial(c, cell(0, top, bot), "SPEED", "車速", "KM/H", 0, 220, 10, 20, 40, fs ? shown(s) : Float.NaN,
                fs ? String.valueOf(Math.round(shown(s))) : "—", "km/h", null);
        else oemDial(c, cell(0, top, bot), "SPEED", "車速", "MPH", 0, 140, 5, 10, 20, fs ? shown(s) : Float.NaN,
                fs ? String.valueOf(Math.round(shown(s))) : "—", "mph", null);
        barStack(c, cell(1, top, bot), "RPM", "回転", 0, 7000, 28, fr ? r.value : Float.NaN, new float[] {0, 2000, 4000, 6000},
                fr ? String.valueOf(Math.round(r.value)) : "—", "rpm", 6000, Float.NaN, null);
        barStack(c, cell(2, top, bot), "COOLANT", "水温", 40, 130, 18, fw ? w.value : Float.NaN, new float[] {40, 70, 100, 130},
                fw ? String.valueOf(Math.round(w.value)) : "—", "°C", 110, 60, null);
    }

    private void dash2(Canvas c, float top, float bot) {
        Param b = find("1103"), l = find("1117");
        boolean fb = fresh(b), fl = fresh(l);
        oemDial(c, cell(0, top, bot), "BATTERY", "電圧", "VOLTS", 10, 16, .25f, .5f, 2, fb ? b.value : Float.NaN,
                fb ? b.text : "—", "V", new float[][] {{10, 11.8f}, {15.2f, 16}});
        float now = econ == null ? -1 : Units.econ(econ.mpgNow);
        String sub = econ != null && econ.litresPerHour > 0 && now < 0 ? "idle " + Theme.num(econ.litresPerHour, 1) + " L/h" : null;
        barStack(c, cell(1, top, bot), "ECONOMY", "燃費", 0, Units.econMax(), 24, now >= 0 ? now : Float.NaN, Units.econScale(),
                now >= 0 ? Theme.num(now, 1) : "—", Units.econUnit(), Float.NaN, Float.NaN, sub);
        barStack(c, cell(2, top, bot), "LOAD", "負荷", 0, 100, 20, fl ? l.value : Float.NaN, new float[] {0, 25, 50, 75, 100},
                fl ? String.valueOf(Math.round(l.value)) : "—", "%", 85, Float.NaN, null);
    }

    // ---------------------------------------------------------------- TRIP 走行

    private static final String[][] TAB_TEXT = {{"THIS TRIP", "今回"}, {"TRIP 1", ""}, {"TRIP 2", ""}, {"WEEK", "週"}, {"MONTH", "月"}};
    private final SimpleDateFormat fHm = new SimpleDateFormat("HH:mm", Locale.UK), fDay = new SimpleDateFormat("d MMM", Locale.UK),
            fD = new SimpleDateFormat("d", Locale.UK), fMonth = new SimpleDateFormat("MMMM", Locale.UK), fWeekday = new SimpleDateFormat("EEE d MMM", Locale.UK);

    private void tripPage(Canvas c, float top, float bot) {
        // tabs
        float gap = 10 * u, tw = (W - 2 * xm - gap * (Trips.N - 1)) / Trips.N, ty0 = top - 4 * u, ty1 = top + 62 * u;
        for (int i = 0; i < Trips.N; i++) {
            RectF r = tabRects[i];
            r.set(xm + i * (tw + gap), ty0, xm + i * (tw + gap) + tw, ty1);
            boolean on = i == tripTab;
            Theme.plate(c, r, on);
            int col = on ? Theme.TXT_DARK : Theme.glyph();
            pSmall.setTextSize(29 * u); pSmall.setShader(null); pSmall.clearShadowLayer(); pSmall.setColor(col); pSmall.setLetterSpacing(0);
            pJp.setTextSize(28 * u); pJp.setShader(null); pJp.clearShadowLayer(); pJp.setColor(col); pJp.setStyle(Paint.Style.FILL_AND_STROKE); pJp.setStrokeWidth(.8f * u);
            String en = TAB_TEXT[i][0], jp = TAB_TEXT[i][1];
            float wen = pSmall.measureText(en), wjp = jp.isEmpty() ? 0 : 10 * u + Theme.jpWidth(jp, pJp);
            float x = r.centerX() - (wen + wjp) / 2;
            c.drawText(en, x, Theme.base(pSmall, r.centerY()), pSmall);
            if (!jp.isEmpty()) Theme.jp(c, jp, x + wen + 10 * u, r.centerY(), pJp);
        }
        Trips t = TripService.trips;
        float y0 = ty1 + 14 * u;
        if (t == null) {
            tmp.set(xm, y0, W - xm, bot);
            Theme.well(c, tmp);
            pLabel.setTextSize(30 * u); pLabel.setColor(Theme.SUB); pLabel.setTextAlign(Paint.Align.CENTER);
            c.drawText("Trip recorder is off · turn it on in Settings (cog)", tmp.centerX(), Theme.base(pLabel, tmp.centerY()), pLabel);
            pLabel.setTextAlign(Paint.Align.LEFT);
            return;
        }
        Trips.B b = t.b[tripTab];
        float hw = (W - 2 * xm) * .36f, g = 14 * u;
        // ECONOMY
        RectF hr = rHero;
        hr.set(xm, y0, xm + hw, bot);
        Theme.well(c, hr);
        boxTitle(c, hr, "ECONOMY", "燃費");
        float py = hr.top + 54 * u, ph = 150 * u;
        tmp.set(hr.left + 16 * u, py, hr.right - 16 * u, py + ph);
        pFill.setShader(Theme.vgrad(py, py + ph, 0xFFE6B02A, 0xFFC48A10));
        c.drawRoundRect(tmp, 6 * u, 6 * u, pFill); pFill.setShader(null);
        pEdge.setStyle(Paint.Style.STROKE); pEdge.setStrokeWidth(2 * u); pEdge.setColor(0xFF5A3C08); c.drawRoundRect(tmp, 6 * u, 6 * u, pEdge);
        String cover = b.engineDist < 16 ? "no engine data yet"
                : b.engineDist >= b.dist - 50 ? "engine data all the way"
                : "for " + Trips.fmt1(Units.dist(b.engineDist)) + " of " + miles(Units.dist(b.dist)) + " " + Units.distUnit();
        pVal.setTextSize(30 * u); pVal.setShader(null); pVal.setColor(0xFF1A1206); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.8f * u);
        c.drawText(fit(cover, pVal, tmp.width() - 28 * u), tmp.left + 14 * u, Theme.base(pVal, py + 30 * u), pVal);
        float mpg = Units.econ(b.mpg());
        pVal.setTextSize(70 * u); pVal.setStrokeWidth(.9f * u);
        pVal.setTextAlign(Paint.Align.RIGHT);
        c.drawText(mpg > 0 ? Theme.num(mpg, 1) : "—", hr.right - 90 * u, Theme.base(pVal, py + ph - 46 * u), pVal);
        pVal.setTextAlign(Paint.Align.LEFT); pVal.setStyle(Paint.Style.FILL);
        pUnit.setTextSize(27 * u); pUnit.setColor(0xFF1A1206);
        c.drawText(Units.econUnit(), hr.right - 82 * u, Theme.base(pUnit, py + ph - 32 * u), pUnit);
        String[][] rows = {
                {"Fuel used", b.fuel > 0 ? Theme.num((float) b.fuel, 1) : "—", "L"},
                {"Idling fuel", b.fuel > 0 ? Theme.num((float) b.idleFuel, 1) : "—", "L"},
                {"Best 5 min", b.best > 0 ? Theme.num(Units.econ(b.best), 1) : "—", Units.econUnit()}};
        float ry = py + ph + 10 * u, rh = (hr.bottom - 12 * u - ry) / rows.length;
        for (int i = 0; i < rows.length; i++) {
            float cy = ry + rh * (i + .5f);
            pLabel.setTextSize(26 * u); pLabel.setColor(Theme.SUB);
            c.drawText(rows[i][0], hr.left + 24 * u, Theme.base(pLabel, cy), pLabel);
            pUnit.setTextSize(22 * u); pUnit.setColor(Theme.SUB);
            float uw = pUnit.measureText(rows[i][2]);
            c.drawText(rows[i][2], hr.right - 24 * u - uw, Theme.base(pUnit, cy + 5 * u), pUnit);
            pVal.setTextSize(36 * u); pVal.setColor(0xFFF4F4EE); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.6f * u);
            pVal.setTextAlign(Paint.Align.RIGHT);
            c.drawText(rows[i][1], hr.right - 32 * u - uw, Theme.base(pVal, cy), pVal);
            pVal.setTextAlign(Paint.Align.LEFT); pVal.setStyle(Paint.Style.FILL);
            if (i < rows.length - 1) { pFill.setColor(0xFF2E2E34); c.drawRect(hr.left + 24 * u, cy + rh / 2 - .75f * u, hr.right - 24 * u, cy + rh / 2 + .75f * u, pFill); }
        }
        // eight figures
        long stop = t.stopNow(tripTab);
        int stops = t.stopsNow(tripTab);
        float avg = b.avgKmh(), rpm = b.avgRpm();
        String[][] cells = {
                {"DISTANCE", "距離", miles(Units.dist(b.dist)), Units.distUnit(), null},
                {"AVG SPEED", "平均", avg >= 0 ? String.valueOf(Math.round(Units.speed(avg))) : "—", Units.speedUnit(), "while moving"},
                {"DRIVING", "走行", Trips.hm(b.drive), "", null},
                {"MAX SPEED", "最高", b.max >= 0 ? String.valueOf(Math.round(Units.speed(b.max))) : "—", Units.speedUnit(), null},
                {"STOPPED", "停車", Trips.hm(stop), "", stops == 1 ? "1 stop" : stops + " stops"},
                {"MIN SPEED", "最低", b.min >= 0 ? String.valueOf(Math.round(Units.speed(b.min))) : "—", Units.speedUnit(), "while moving"},
                {"TOTAL TIME", "合計", Trips.hm(b.drive + stop), "", since(t, b)},
                {"AVG RPM", "回転", rpm > 0 ? String.valueOf(Math.round(rpm / 10) * 10) : "—", "rpm", null}};
        float gx0 = xm + hw + g, cw = (W - xm - gx0 - g) / 2, rh2 = (bot - y0 - 3 * 12 * u) / 4;
        for (int i = 0; i < cells.length; i++) {
            float x0 = gx0 + (i % 2) * (cw + g), yy = y0 + (i / 2) * (rh2 + 12 * u);
            tmp.set(x0, yy, x0 + cw, yy + rh2);
            stat(c, tmp, cells[i][0], cells[i][1], cells[i][2], cells[i][3], cells[i][4]);
        }
    }

    private void stat(Canvas c, RectF r, String label, String jp, String value, String unit, String sub) { stat(c, r, label, jp, value, unit, sub, 0xFFF4F4EE, 1f); }

    /** ls: label size (1 = normal; SNOW uses 1.5 so THROTTLE / RPM / SPEED / SLIP read at a glance). */
    private void stat(Canvas c, RectF r, String label, String jp, String value, String unit, String sub, int valCol, float ls) {
        Theme.well(c, r);
        float ty = r.top + (ls > 1 ? 27 : 22) * u;
        pSmall.setTextSize(25 * ls * u); pSmall.setShader(null); pSmall.clearShadowLayer(); pSmall.setColor(Theme.glyph()); pSmall.setLetterSpacing(0);
        c.drawText(label, r.left + 16 * u, Theme.base(pSmall, ty), pSmall);
        pJp.setTextSize(24 * ls * u); pJp.setShader(null); pJp.clearShadowLayer(); pJp.setColor(Theme.glyph()); pJp.setStyle(Paint.Style.FILL_AND_STROKE); pJp.setStrokeWidth(.8f * u);
        Theme.jp(c, jp, r.left + 16 * u + pSmall.measureText(label) + 8 * u, ty, pJp);
        float vy = r.bottom - 27 * u;
        if (sub != null) { pLabel.setTextSize(23 * u); pLabel.setColor(0xFFA8A69E); c.drawText(sub, r.left + 16 * u, Theme.base(pLabel, vy + 2 * u), pLabel); }
        float uw = 0;
        if (!unit.isEmpty()) {
            pUnit.setTextSize(23 * u); pUnit.setColor(Theme.SUB);
            uw = pUnit.measureText(unit) + 7 * u;
            c.drawText(unit, r.right - 16 * u - pUnit.measureText(unit), Theme.base(pUnit, vy + 8 * u), pUnit);
        }
        pVal.setTextSize(46 * u); pVal.setShader(null); pVal.setColor(valCol); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.8f * u);
        pVal.setTextAlign(Paint.Align.RIGHT);
        c.drawText(value, r.right - 16 * u - uw, Theme.base(pVal, vy), pVal);
        pVal.setTextAlign(Paint.Align.LEFT); pVal.setStyle(Paint.Style.FILL);
    }

    private static String miles(float m) { return m >= 100 ? String.valueOf(Math.round(m)) : Theme.num(m, 1); }

    private String since(Trips t, Trips.B b) {
        if (b.empty()) return null;
        switch (tripTab) {
            case Trips.THIS: return t.tripOpen ? "since " + fHm.format(new Date(b.start)) : fHm.format(new Date(b.start)) + " – " + fHm.format(new Date(b.end));
            case Trips.WEEK: return "from " + fWeekday.format(new Date(b.start));
            case Trips.MONTH: return fMonth.format(new Date(b.start));
            default: return "since " + fDay.format(new Date(b.start));
        }
    }

    private String tripBarText() {
        Trips t = TripService.trips;
        if (t == null) return "Trip recorder off · Settings";
        Trips.B b = t.b[tripTab];
        String src = t.source.isEmpty() ? "no GPS fix yet" : t.source.equals("car") ? "speed and fuel from the car" : running ? "GPS · engine data on" : "GPS · the light adds engine data";
        switch (tripTab) {
            case Trips.THIS:
                if (t.tripOpen) return "This trip · " + src;
                return b.empty() ? "Starts when you move · " + src : "Last trip · ended " + fHm.format(new Date(b.end));
            case Trips.T1: case Trips.T2: return Trips.NAMES[tripTab].charAt(0) + Trips.NAMES[tripTab].substring(1).toLowerCase(Locale.UK) + " · since " + fDay.format(new Date(b.start)) + " · RESET to start again";
            case Trips.WEEK: return "This week · Monday to Sunday · " + src;
            default: return fMonth.format(new Date(b.start)) + " · " + src;
        }
    }

    private void boxTitle(Canvas c, RectF r, String label, String jp) {
        float ly = r.top + 28 * u;
        pSmall.setTextSize(30 * u); pSmall.setShader(null); pSmall.setColor(Theme.glyph()); pSmall.clearShadowLayer(); pSmall.setLetterSpacing(0);
        c.drawText(label, r.left + 18 * u, Theme.base(pSmall, ly), pSmall);
        pJp.setTextSize(30 * u); pJp.setShader(null); pJp.setColor(Theme.glyph()); pJp.clearShadowLayer(); pJp.setStyle(Paint.Style.FILL_AND_STROKE); pJp.setStrokeWidth(.8f * u);
        Theme.jp(c, jp, r.left + 18 * u + pSmall.measureText(label) + 10 * u, ly, pJp);
    }

    /** Speedo-style dial (270° sweep, bold yellow ticks, big numerals, red needle, odometer-style window). */
    private void oemDial(Canvas c, RectF r, String label, String jp, String badge, float lo, float hi, float step, float thick, float num,
                         float value, String lcd, String lcdUnit, float[][] zones) {
        Theme.well(c, r);
        boxTitle(c, r, label, jp);
        float R = Math.min(r.width() / 2 - 14 * u, (r.height() - 150 * u) / 1.62f), cx = r.centerX(), cy = r.top + 58 * u + R;
        if (zones != null) for (float[] z : zones) {
            float a0 = oemAng(z[0], lo, hi), a1 = oemAng(z[1], lo, hi);
            oval.set(cx - .985f * R, cy - .985f * R, cx + .985f * R, cy + .985f * R);
            pLine.setColor(RED); pLine.setStrokeWidth(5 * u); pLine.setStrokeCap(Paint.Cap.BUTT);
            c.drawArc(oval, -a0, a0 - a1, false, pLine);
        }
        int n = Math.round((hi - lo) / step);
        pLine.setStrokeCap(Paint.Cap.BUTT);
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k <= n; k++) {
                float v = lo + k * step;
                boolean th = Math.abs((v - lo) / thick - Math.round((v - lo) / thick)) < 1e-3;
                double a = Math.toRadians(oemAng(v, lo, hi));
                float cs = (float) Math.cos(a), sn = (float) Math.sin(a), r0 = R * (th ? .80f : .87f), w = (th ? 9 : 4) * u;
                if (pass == 0) { pLine.setColor(0x5AFFE85A); pLine.setStrokeWidth(w + 6 * u); }      // soft glow
                else { pLine.setColor(k % 2 == 0 ? OEM_TOP : OEM_BOT); pLine.setStrokeWidth(w); }
                c.drawLine(cx + r0 * cs, cy - r0 * sn, cx + R * cs, cy - R * sn, pLine);
            }
        }
        pVal.setTextSize(32 * u); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.8f * u); pVal.setTextAlign(Paint.Align.CENTER); pVal.clearShadowLayer();
        for (int k = 0; k <= n; k++) {
            float v = lo + k * step;
            if (Math.abs((v - lo) / num - Math.round((v - lo) / num)) > 1e-3) continue;
            double a = Math.toRadians(oemAng(v, lo, hi));
            float tx = cx + .66f * R * (float) Math.cos(a), ty = cy - .66f * R * (float) Math.sin(a);
            Theme.grad(pVal, ty, OEM_TOP, OEM_BOT);
            c.drawText(Math.abs(v - Math.round(v)) < 1e-3 ? String.valueOf(Math.round(v)) : String.valueOf(v), tx, Theme.base(pVal, ty), pVal);
        }
        pVal.setTextAlign(Paint.Align.LEFT); pVal.setStyle(Paint.Style.FILL);
        // badge
        float bw = 80 * u, by = cy - .30f * R;
        tmp.set(cx - bw / 2, by - 14 * u, cx + bw / 2, by + 14 * u);
        pFill.setShader(null); pFill.setColor(0xFF1A1A1C); c.drawRoundRect(tmp, 3 * u, 3 * u, pFill);
        pEdge.setStyle(Paint.Style.STROKE); pEdge.setStrokeWidth(1.5f * u); pEdge.setColor(0xFF2E2E32); c.drawRoundRect(tmp, 3 * u, 3 * u, pEdge);
        pUnit.setTextSize(23 * u); pUnit.setColor(0xFFB8B8B8); pUnit.setTextAlign(Paint.Align.CENTER);
        c.drawText(badge, cx, Theme.base(pUnit, by), pUnit);
        pUnit.setTextAlign(Paint.Align.LEFT);
        // needle with glow
        boolean have = !Float.isNaN(value);
        double a = Math.toRadians(oemAng(have ? Math.max(lo, Math.min(hi, value)) : lo, lo, hi));
        float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
        float tx = cx + .93f * R * cs, ty = cy - .93f * R * sn, bx = cx - .08f * R * cs, by2 = cy + .08f * R * sn;
        pLine.setStrokeCap(Paint.Cap.ROUND);
        if (have) { pLine.setColor(0x60FF2814); pLine.setStrokeWidth(13 * u); c.drawLine(bx, by2, tx, ty, pLine); }
        pLine.setColor(have ? OEM_NEEDLE : 0xFF6A6A6A); pLine.setStrokeWidth(5 * u); c.drawLine(bx, by2, tx, ty, pLine);
        pLine.setStrokeCap(Paint.Cap.BUTT);
        pFill.setColor(0xFF0C0C0E); c.drawCircle(cx, cy, 26 * u, pFill);
        pEdge.setStrokeWidth(2); pEdge.setColor(0xFF26262A); c.drawCircle(cx, cy, 26 * u, pEdge);
        // odometer-style window
        float lw = 190 * u, lh = 70 * u, ly = r.bottom - 16 * u - lh;
        tmp.set(cx - lw / 2, ly, cx + lw / 2, ly + lh);
        pFill.setShader(Theme.vgrad(ly, ly + lh, 0xFFE6B02A, 0xFFC48A10));
        c.drawRoundRect(tmp, 6 * u, 6 * u, pFill); pFill.setShader(null);
        pEdge.setStrokeWidth(2 * u); pEdge.setColor(0xFF5A3C08); c.drawRoundRect(tmp, 6 * u, 6 * u, pEdge);
        pVal.setTextSize(52 * u); pVal.setShader(null); pVal.setColor(0xFF1A1206); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.8f * u);
        pVal.setTextAlign(Paint.Align.RIGHT);
        c.drawText(lcd, cx + 18 * u, Theme.base(pVal, ly + lh / 2), pVal);
        pVal.setTextAlign(Paint.Align.LEFT); pVal.setStyle(Paint.Style.FILL);
        pUnit.setTextSize(25.3f * u); pUnit.setColor(0xFF1A1206);
        c.drawText(lcdUnit, cx + 26 * u, Theme.base(pUnit, ly + lh / 2 + 6 * u), pUnit);
    }

    private static float oemAng(float v, float lo, float hi) { return 225 - 270 * (v - lo) / (hi - lo); }

    /** 燃費情報-style bar stack: bars widen going up, salmon when lit, scale lines + numbers in cluster yellow. */
    private void barStack(Canvas c, RectF r, String label, String jp, float lo, float hi, int n, float value, float[] labels,
                          String readout, String unit, float hot, float cold, String sub) {
        Theme.well(c, r);
        boxTitle(c, r, label, jp);
        float py = r.top + 54 * u, ph = 80 * u;
        tmp.set(r.left + 16 * u, py, r.right - 16 * u, py + ph);
        pFill.setShader(Theme.vgrad(py, py + ph, 0xFFE6B02A, 0xFFC48A10));
        c.drawRoundRect(tmp, 6 * u, 6 * u, pFill); pFill.setShader(null);
        pEdge.setStyle(Paint.Style.STROKE); pEdge.setStrokeWidth(2 * u); pEdge.setColor(0xFF5A3C08); c.drawRoundRect(tmp, 6 * u, 6 * u, pEdge);
        pVal.setTextSize(58 * u); pVal.setShader(null); pVal.setColor(0xFF1A1206); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.9f * u);
        pVal.setTextAlign(Paint.Align.RIGHT);
        c.drawText(readout, r.right - 104 * u, Theme.base(pVal, py + ph / 2), pVal);
        pVal.setTextAlign(Paint.Align.LEFT); pVal.setStyle(Paint.Style.FILL);
        pUnit.setTextSize(25 * u); pUnit.setColor(0xFF1A1206);
        c.drawText(unit, r.right - 96 * u, Theme.base(pUnit, py + ph / 2 + 8 * u), pUnit);
        if (sub != null) {        // note inside the amber read-out (e.g. "idle 1.5 L/h"): bold and bigger so it reads at a glance
            pVal.setTextSize(28 * u); pVal.setShader(null); pVal.setColor(0xFF1A1206); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.7f * u);
            c.drawText(fit(sub, pVal, r.width() * .5f), r.left + 26 * u, Theme.base(pVal, py + ph / 2), pVal);
            pVal.setStyle(Paint.Style.FILL);
        }
        float top = py + ph + 24 * u, bot = r.bottom - 26 * u, bx0 = r.left + 34 * u, wmin = 90 * u, wmax = r.width() - 34 * u - 120 * u;
        float pitch = (bot - top) / n, bh = pitch * .62f;
        int lit = Float.isNaN(value) ? 0 : Math.max(1, Math.round((value - lo) / (hi - lo) * n));
        pEdge.setStrokeWidth(1);
        for (int i = 0; i < n; i++) {
            float f = i / (float) (n - 1), w = wmin + (wmax - wmin) * (float) Math.pow(f, 1.6), yb = bot - i * pitch, yt = yb - bh;
            float vmid = lo + (i + .5f) / n * (hi - lo);
            boolean isHot = !Float.isNaN(hot) && vmid >= hot, isCold = !Float.isNaN(cold) && vmid < cold;
            if (i < lit) {
                pFill.setColor(isHot ? 0xFFE8503A : isCold ? 0xFF5AA8F0 : BAR_LIT);
                c.drawRect(bx0, yt, bx0 + w, yb, pFill);
                pFill.setColor(isHot ? 0xFFFF8A70 : isCold ? 0xFFA8D4FF : BAR_LIT_HI);
                c.drawRect(bx0, yt, bx0 + w, yt + bh * .4f, pFill);
            } else {
                pFill.setColor(isHot ? 0xFF4A1410 : isCold ? 0xFF14243C : BAR_OFF);
                c.drawRect(bx0, yt, bx0 + w, yb, pFill);
                pEdge.setColor(isHot ? 0xFF6E2E2E : isCold ? 0xFF2A4466 : BAR_OFF_EDGE);
                c.drawRect(bx0, yt, bx0 + w, yb, pEdge);
            }
        }
        pVal.setTextSize(30 * u); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.6f * u); pVal.setTextAlign(Paint.Align.RIGHT);
        for (float v : labels) {
            float fi = Math.max(0, Math.min(n - 1, (v - lo) / (hi - lo) * n - .5f));
            int ii = Math.round(fi);
            float w = wmin + (wmax - wmin) * (float) Math.pow(ii / (float) (n - 1), 1.6), yb = bot - ii * pitch - bh / 2;
            String s = Math.abs(v - Math.round(v)) < 1e-3 ? String.valueOf(Math.round(v)) : String.valueOf(v);
            float tw = pVal.measureText(s);
            pRule.setColor(OEM_BOT); pRule.setStrokeWidth(2 * u);
            c.drawLine(bx0 + w, yb, r.right - 14 * u - tw - 6 * u, yb, pRule);
            Theme.grad(pVal, yb, OEM_TOP, OEM_BOT);
            c.drawText(s, r.right - 14 * u, Theme.base(pVal, yb), pVal);
        }
        pVal.setTextAlign(Paint.Align.LEFT);
        pVal.setStyle(Paint.Style.FILL);
    }

    // ---------------------------------------------------------------- GAUGES

    /** Range and red zone for a gauge: {lo, hi, redFrom (NaN = none)}. */
    private float[] gaugeRange(Param p) {
        switch (p.id) {
            case "1201": case "1219": return new float[] {0, 8000, 6000};
            case "1209": return new float[] {0, 40, Float.NaN};
            case "1101": return new float[] {0, 120, 100};
            case "1103": return new float[] {10, 16, 15.2f};
            case "110A": return new float[] {0, 60, Float.NaN};
            case "1206": case "1207": return new float[] {0, 10, 8};
            case "1106": return new float[] {0, 80, 60};
            case "120F": case "1210": case "120D": case "120E": case "1204": return new float[] {0, 5, Float.NaN};
            case "1117": return new float[] {0, 100, 85};
            case "121A": case "1102": return new float[] {0, Units.metric ? 220 : 150, Float.NaN};
            case "1123": case "1124": case "1125": case "1126": return new float[] {50, 150, Float.NaN};
            case "1118": case "1119": case "111A": case "111B": return new float[] {0, 1, Float.NaN};
            case "1135": case "1163": return new float[] {-10, 50, Float.NaN};
            default: {
                float hi = Math.max(1, Math.abs(p.max == -Float.MAX_VALUE ? 1 : p.max) * 1.5f);
                float mag = (float) Math.pow(10, Math.floor(Math.log10(hi)));
                hi = (float) Math.ceil(hi / mag) * mag;
                return new float[] {Math.min(0, p.min == Float.MAX_VALUE ? 0 : p.min), hi, Float.NaN};
            }
        }
    }

    private void gauges(Canvas c, float top, float bot) {
        float gap = 10 * u, cw = (W - 2 * xm - 2 * gap) / 3, ch = (bot - top - 2 * gap) / 3;
        for (int k = 0; k < 9; k++) {
            int i = k % 3, j = k / 3;
            RectF r = gaugeRects[k];
            r.set(xm + i * (cw + gap), top + j * (ch + gap), xm + i * (cw + gap) + cw, top + j * (ch + gap) + ch);
            Param p = k < gaugeIds.length ? find(gaugeIds[k]) : null;
            gauge(c, r, p);
        }
    }

    private void gauge(Canvas c, RectF r, Param p) {
        Theme.well(c, r);
        if (p == null) return;
        float[] rg = gaugeRange(p);
        float lo = rg[0], hi = rg[1];
        float R = r.height() - 60 * u, cx = r.left + 34 * u + R, cy = r.bottom - 24 * u, band = 15 * u;
        boolean f = fresh(p);
        float v = f ? shown(p) : lo;
        float frac = Math.max(0, Math.min(1, (v - lo) / (hi - lo)));
        // track and fill (Android arcs: 180° = left, sweeping clockwise over the top)
        oval.set(cx - R + band / 2, cy - R + band / 2, cx + R - band / 2, cy + R - band / 2);
        pLine.setStrokeCap(Paint.Cap.BUTT); pLine.setStrokeWidth(band); pLine.setColor(0xFF1E1E22);
        c.drawArc(oval, 180, 180, false, pLine);
        if (f && frac > 0) {
            pLine.setColor(OEM_BOT); c.drawArc(oval, 180, 180 * frac, false, pLine);
            oval.set(cx - R + band * .275f, cy - R + band * .275f, cx + R - band * .275f, cy + R - band * .275f);
            pLine.setStrokeWidth(band * .55f); pLine.setColor(OEM_TOP); c.drawArc(oval, 180, 180 * frac, false, pLine);
        }
        if (!Float.isNaN(rg[2])) {
            float f0 = (rg[2] - lo) / (hi - lo);
            oval.set(cx - R - 6.5f * u, cy - R - 6.5f * u, cx + R + 6.5f * u, cy + R + 6.5f * u);
            pLine.setStrokeWidth(5 * u); pLine.setColor(RED);
            c.drawArc(oval, 180 + 180 * f0, 180 * (1 - f0), false, pLine);
        }
        // ticks and numbers (lo, middle, hi) in cluster yellow
        pVal.setTextSize(23 * u); pVal.setStyle(Paint.Style.FILL); pVal.setTextAlign(Paint.Align.CENTER); pVal.clearShadowLayer();
        for (int k = 0; k <= 8; k++) {
            double a = Math.PI - Math.PI * k / 8;
            boolean maj = k % 2 == 0;
            float r0 = R + (maj ? 2 : 4) * u, r1 = R + (maj ? 16 : 11) * u, cs = (float) Math.cos(a), sn = (float) Math.sin(a);
            pLine.setStrokeWidth((maj ? 3 : 2) * u); pLine.setColor(k % 2 == 0 ? OEM_TOP : OEM_BOT);
            c.drawLine(cx + r0 * cs, cy - r0 * sn, cx + r1 * cs, cy - r1 * sn, pLine);
            if (k == 0 || k == 4 || k == 8) {
                float lv = lo + (hi - lo) * k / 8, rt = R + 26 * u, tx = cx + rt * cs, ty = cy - rt * sn + (k != 4 ? 8 * u : 0);
                Theme.grad(pVal, ty, OEM_TOP, OEM_BOT);
                c.drawText(nice(lv, hi - lo), tx, Theme.base(pVal, ty), pVal);
            }
        }
        pVal.setTextAlign(Paint.Align.LEFT);
        pLine.setStrokeWidth(3 * u); pLine.setColor(OEM_TOP);
        c.drawLine(cx - R - 2 * u, cy, cx - R + band + 2 * u, cy, pLine);
        c.drawLine(cx + R - band - 2 * u, cy, cx + R + 2 * u, cy, pLine);
        // name, value, unit (white) to the right
        float vx = (cx + R + 36 * u + r.right) / 2, vc = r.centerY(), room = r.right - (cx + R + 36 * u) - 8 * u;
        pLabel.setTextSize(25.3f * u); Theme.grad(pLabel, vc - 36 * u, Theme.READ_TOP, Theme.READ_BOT); pLabel.setTextAlign(Paint.Align.CENTER);
        c.save(); c.scale(1, 1.15f, 0, vc - 36 * u);
        c.drawText(fit(p.name.length() <= 16 ? p.name : p.shortName, pLabel, room), vx, Theme.base(pLabel, vc - 36 * u), pLabel);
        c.restore();
        pLabel.setShader(null); pLabel.setTextAlign(Paint.Align.LEFT);
        String t = !f ? "—" : (p.id.equals("110A") && engineStopped()) ? "—" : isSpeed(p.id) ? String.valueOf(Math.round(shown(p))) : p.text;
        float fs = 46 * u;
        pVal.setTextSize(fs); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.8f * u);
        while (pVal.measureText(t) > room && fs > 24 * u) { fs -= 2 * u; pVal.setTextSize(fs); }
        Theme.grad(pVal, vc + 4 * u, Theme.READ_TOP, Theme.READ_BOT); Theme.headerShadow(pVal); pVal.setTextAlign(Paint.Align.CENTER);
        c.drawText(t, vx, Theme.base(pVal, vc + 4 * u), pVal);
        pVal.clearShadowLayer(); pVal.setStyle(Paint.Style.FILL); pVal.setTextAlign(Paint.Align.LEFT);
        pUnit.setTextSize(20.7f * u); pUnit.setColor(Theme.SUB); pUnit.setTextAlign(Paint.Align.CENTER);
        c.drawText(shownUnit(p), vx, Theme.base(pUnit, vc + 42 * u), pUnit);
        pUnit.setTextAlign(Paint.Align.LEFT);
    }

    // ---------------------------------------------------------------- SWITCHES

    private Param swByte(String id) {
        for (Param p : switchBytes) if (p.id.equals(id)) return p;
        return null;
    }

    int switchesOn() {
        int n = 0;
        for (Switches.Sw s : switches) if (Switches.state(s, swByte(s.id)) == 1) n++;
        return n;
    }

    // ---------------------------------------------------------------- SNOW 雪道 (hidden page: opens with the Snow switch)

    int snowReturn = P_DASH;                // page to go back to when Snow is switched off (or BACK)
    boolean demo; long demoStart;           // DEMO: cycles idle → green → amber → red with made-up readings
    String snowText = "Snow mode · waiting for readings";
    boolean snowSwitch;                     // the car's Snow switch is on (set by the activity)
    private long redUntil;
    private android.graphics.Bitmap snowBase;
    private final android.graphics.Bitmap[] snowArt = new android.graphics.Bitmap[4];
    private byte[] snowMask, snowGlow;
    private boolean snowArtFailed;
    private final RectF rPic = new RectF();
    private final Path clip = new Path();
    private final Paint pBmp = new Paint(Paint.FILTER_BITMAP_FLAG);
    static final int[] SNOW_COL = {0xFFF2D21B, 0xFF3CDC78, 0xFFF0A030, 0xFFFF3B30};      // text / frame: ready, grip, ease off, wheelspin
    private static final int[] WHEEL_RGB = {0, 0x28F06E, 0xFF8000, 0xFF1E1E};            // wheel tint (idle keeps the picture's own yellow)
    private static final String[] SNOW_WORD = {"READY", "GRIP", "EASE OFF", "WHEELSPIN"};
    private static final String[] SNOW_MSG = {"Ready · pull away gently", "Gentle throttle · good grip", "Throttle heavy · ease off a little", "Rear wheels spinning · lift off"};

    private final Runnable snowTick = new Runnable() {
        @Override public void run() { if (page == P_SNOW) { invalidate(); postDelayed(this, demo ? 100 : 500); } }
    };

    private void snowPage(Canvas c, float top, float bot) {
        long now = System.currentTimeMillis();
        float pct, rpm, kmh, sl; int st;
        if (demo) {
            long t = (SystemClock.uptimeMillis() - demoStart) % 16000;
            st = (int) (t / 4000);
            float f = (t % 4000) / 4000f, w = (float) Math.sin(t / 260.0);
            switch (st) {
                case Snow.IDLE: pct = 0; rpm = 700 + 8 * w; kmh = 0; sl = 0; break;
                case Snow.GREEN: pct = 12 + 3 * w; rpm = 1100 + 160 * f; kmh = 2 + 10 * f; sl = 1.5f + w; break;
                case Snow.AMBER: pct = 31 + 4 * w; rpm = 1950 + 180 * w; kmh = 12 + 3 * f; sl = 8 + 2 * w; break;
                default: pct = 47 + 3 * w; rpm = 3150 + 220 * w; kmh = 7 + 3 * (float) Math.sin(t / 170.0); sl = 36 + 6 * w; break;
            }
        } else {
            Param r = rpm(), s = speed();
            pct = running ? Snow.throttle(now) : Float.NaN;
            rpm = fresh(r) ? r.value : Float.NaN;
            kmh = fresh(s) ? s.value * TripFeed.speedFactor : Float.NaN;
            sl = running ? Snow.slipNow(now) : Float.NaN;
            st = running ? Snow.state(pct, kmh, sl, Snow.flare(now)) : Snow.IDLE;
            if (st == Snow.RED) redUntil = now + 1500; else if (now < redUntil) st = Snow.RED;   // hold red a moment so it's seen
        }
        boolean live = demo || running;
        int col = SNOW_COL[st];
        snowText = (demo ? "Snow demo" : snowSwitch ? "Snow mode on" : "Snow screen") + " · "
                + (live ? SNOW_MSG[st] : "Tap the red light for live data, or DEMO");
        // tiles
        float lw = 290 * u, g = 12 * u, th = (bot - top - 3 * g) / 4;
        String[][] tiles = {
                {"THROTTLE", "アクセル", Float.isNaN(pct) ? "—" : String.valueOf(Math.round(pct)), "%"},
                {"RPM", "回転", Float.isNaN(rpm) ? "—" : String.valueOf(Math.round(rpm / 10) * 10), ""},
                {"SPEED", "車速", Float.isNaN(kmh) ? "—" : String.valueOf(Math.round(Units.speed(kmh))), Units.speedUnit()},
                {"SLIP", "空転", Float.isNaN(sl) ? "—" : String.valueOf(Math.round(sl)), "%"}};
        for (int i = 0; i < 4; i++) {
            float y = top + i * (th + g);
            tmp.set(xm, y, xm + lw, y + th);
            boolean coloured = live && (i == 0 || i == 3) && !tiles[i][2].equals("—");
            stat(c, tmp, tiles[i][0], tiles[i][1], tiles[i][2], tiles[i][3], null, coloured ? col : 0xFFF4F4EE, 1.2f);
        }
        // picture
        rPic.set(xm + lw + 14 * u, top, W - xm, bot);
        android.graphics.Bitmap b = snowArt(st);
        float rad = 10 * u;
        if (b == null) Theme.well(c, rPic);
        else {
            float s = Math.max(rPic.width() / b.getWidth(), rPic.height() / b.getHeight());
            c.save();
            clip.reset(); clip.addRoundRect(rPic, rad, rad, Path.Direction.CW); c.clipPath(clip);
            pFill.setShader(null); pFill.setColor(0xFF080A10); c.drawRect(rPic, pFill);
            c.translate(rPic.centerX() - b.getWidth() * s / 2, rPic.centerY() - b.getHeight() * s / 2);
            c.scale(s, s);
            c.drawBitmap(b, 0, 0, pBmp);
            c.restore();
        }
        // status word, top left of the picture
        if (live) {
            pVal.setTextSize(42 * u); pVal.setShader(null); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(1.2f * u);
            pVal.setTextAlign(Paint.Align.LEFT); pVal.setLetterSpacing(.02f);
            float tw = pVal.measureText(SNOW_WORD[st]), bx = rPic.left + 22 * u, by = rPic.top + 13 * u;
            tmp.set(bx, by, bx + tw + 44 * u, by + 62 * u);
            pFill.setShader(null); pFill.setColor(0xB9000000); c.drawRoundRect(tmp, 10 * u, 10 * u, pFill);
            pEdge.setStyle(Paint.Style.STROKE); pEdge.setStrokeWidth(2 * u); pEdge.setColor(col); c.drawRoundRect(tmp, 10 * u, 10 * u, pEdge);
            pVal.setColor(col);
            c.drawText(SNOW_WORD[st], bx + 22 * u, Theme.base(pVal, tmp.centerY()), pVal);
            pVal.setStyle(Paint.Style.FILL); pVal.setLetterSpacing(0);
        }
    }

    /** The van picture with its wheels tinted for a state (made once per state, then kept). */
    private android.graphics.Bitmap snowArt(int st) {
        if (snowArtFailed) return null;
        try {
            if (snowBase == null) {
                android.content.res.AssetManager am = getContext().getAssets();
                java.io.InputStream in = am.open("snow_van.jpg");
                snowBase = android.graphics.BitmapFactory.decodeStream(in); in.close();
                in = am.open("snow_wheels.png");
                android.graphics.Bitmap wb = android.graphics.BitmapFactory.decodeStream(in); in.close();
                int n = wb.getWidth() * wb.getHeight();
                int[] px = new int[n];
                wb.getPixels(px, 0, wb.getWidth(), 0, 0, wb.getWidth(), wb.getHeight());
                wb.recycle();
                snowMask = new byte[n]; snowGlow = new byte[n];
                for (int i = 0; i < n; i++) { snowMask[i] = (byte) (px[i] >> 16); snowGlow[i] = (byte) (px[i] >> 8); }
            }
            if (st == Snow.IDLE) return snowBase;
            if (snowArt[st] != null) return snowArt[st];
            int w = snowBase.getWidth(), h = snowBase.getHeight(), n = w * h;
            int[] px = new int[n];
            snowBase.getPixels(px, 0, w, 0, 0, w, h);
            int rgb = WHEEL_RGB[st];
            float cr = rgb >> 16 & 255, cg = rgb >> 8 & 255, cb = rgb & 255;
            for (int i = 0; i < n; i++) {
                int m = snowMask[i] & 255, gl = snowGlow[i] & 255;
                if (m == 0 && gl == 0) continue;
                int p = px[i];
                float r = p >> 16 & 255, gg = p >> 8 & 255, bb = p & 255;
                float lum = Math.min(1f, (r * .299f + gg * .587f + bb * .114f) / 255f * 1.2f), k;
                float vr, vg, vb;
                if (lum < .5f) { k = .1f + .9f * lum / .5f; vr = cr * k; vg = cg * k; vb = cb * k; }
                else { k = (lum - .5f) / .5f; vr = cr + (153 - .6f * cr) * k; vg = cg + (153 - .6f * cg) * k; vb = cb + (153 - .6f * cb) * k; }
                float mf = m / 255f, gf = gl / 255f * .34f;
                int nr = Math.min(255, (int) (r + (vr - r) * mf + cr * gf));
                int ng = Math.min(255, (int) (gg + (vg - gg) * mf + cg * gf));
                int nb = Math.min(255, (int) (bb + (vb - bb) * mf + cb * gf));
                px[i] = 0xFF000000 | nr << 16 | ng << 8 | nb;
            }
            return snowArt[st] = android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888);
        } catch (Exception | OutOfMemoryError e) { snowArtFailed = true; return null; }
    }

    private void switchesPage(Canvas c, RectF r) {
        Theme.well(c, r);
        float listTop = r.top + 10 * u, listBot = r.bottom - 10 * u, gapX = 12 * u, rowH = 64 * u;
        float colW = (r.width() - 32 * u - 2 * gapX) / 3;
        int rows = (switches.length + 2) / 3;
        maxScroll = Math.max(0, rows * rowH - (listBot - listTop));
        if (scroll > maxScroll) scroll = maxScroll;
        long now = System.currentTimeMillis();
        boolean glowing = false;
        c.save();
        c.clipRect(r.left + 2 * u, listTop, r.right - 2 * u, listBot);
        for (int k = 0; k < switches.length; k++) {
            Switches.Sw s = switches[k];
            int col = k % 3, row = k / 3;
            float x0 = r.left + 16 * u + col * (colW + gapX), y0 = listTop + row * rowH - scroll + 5 * u;
            if (y0 > listBot || y0 + rowH < listTop) continue;
            Param b = swByte(s.id);
            int st = Switches.state(s, b);
            if (k < swLast.length) {
                if (st != swLast[k] && swLast[k] != -2 && st >= 0 && swLast[k] >= 0) swChanged[k] = now;
                swLast[k] = st;
            }
            tmp.set(x0, y0, x0 + colW, y0 + rowH - 10 * u);
            Theme.plate(c, tmp, false);
            if (k < swChanged.length && now - swChanged[k] < 3000) {
                glowing = true;
                pEdge.setStyle(Paint.Style.STROKE); pEdge.setStrokeWidth(3 * u); pEdge.setColor(Theme.glyph());
                c.drawRoundRect(tmp, 8 * u, 8 * u, pEdge);
            }
            float cy = tmp.centerY(), pillW = 96 * u, pillH = 38 * u;
            pLabel.setTextSize(25.3f * u); Theme.grad(pLabel, cy, Theme.top(), Theme.bot());
            c.save(); c.scale(1, 1.15f, 0, cy);
            c.drawText(fit(s.name, pLabel, colW - pillW - 34 * u), x0 + 16 * u, Theme.base(pLabel, cy), pLabel);
            c.restore();
            pLabel.setShader(null);
            RectF pill = new RectF(tmp.right - 12 * u - pillW, cy - pillH / 2, tmp.right - 12 * u, cy + pillH / 2);
            String t;
            if (st == 1) { Theme.plate(c, pill, true); t = s.on.toUpperCase(Locale.UK); pBtn.setColor(Theme.TXT_DARK); }
            else {
                pFill.setShader(null); pFill.setColor(0xFF141416); c.drawRoundRect(pill, 6 * u, 6 * u, pFill);
                pEdge.setStyle(Paint.Style.STROKE); pEdge.setStrokeWidth(1.5f * u); pEdge.setColor(0xFF3A3A40); c.drawRoundRect(pill, 6 * u, 6 * u, pEdge);
                t = st == 0 ? s.off.toUpperCase(Locale.UK) : b != null && b.state == Param.REFUSED ? "N/A" : "—";
                pBtn.setColor(st == 0 ? 0xFFB8B8B8 : 0xFF6A6A6A);
            }
            pBtn.setTextSize(23 * u); pBtn.setShader(null); pBtn.clearShadowLayer(); pBtn.setTextAlign(Paint.Align.CENTER); pBtn.setLetterSpacing(.04f);
            Theme.tall(c, t, pill.centerX(), cy, pBtn);
            pBtn.setTextAlign(Paint.Align.LEFT); pBtn.setLetterSpacing(0);
        }
        c.restore();
        if (maxScroll > 0) {
            float track = listBot - listTop, bh = Math.max(30 * u, track * track / (track + maxScroll)), by = listTop + (track - bh) * (scroll / maxScroll);
            pFill.setShader(null); pFill.setColor(Theme.glyph()); pFill.setAlpha(150);
            c.drawRoundRect(r.right - 9 * u, by, r.right - 4 * u, by + bh, 3 * u, 3 * u, pFill);
            pFill.setAlpha(255);
        }
        if (glowing) postInvalidateDelayed(500);
    }

    // ---------------------------------------------------------------- TRENDS

    static String[] slotIds(String[][] slots) {
        List<String> l = new ArrayList<>();
        for (String[] s : slots) for (String id : s) { l.add(id); if (id.equals("1201")) l.add(id); }
        return l.toArray(new String[0]);
    }

    private static final int[] SERIES_COL = {0xFFFF8E3A, 0xFFF2F2EE};

    private void trends(Canvas c, float top, float bot) {
        float gap = 10 * u, h = (bot - top - 3 * gap) / 4;
        long now = System.currentTimeMillis(), since = now - 60000;
        for (int k = 0; k < 4; k++) {
            RectF r = strips[k];
            r.set(xm, top + k * (h + gap), W - xm, top + k * (h + gap) + h);
            Theme.well(c, r);
            String[] ids = slots[k];
            Param p0 = find(ids[0]);
            String title = p0 == null ? ids[0] : (ids.length > 1 ? pairName(p0) : p0.shortName);
            pSmall.setTextSize(27.6f * u); pSmall.setColor(Theme.glyph()); pSmall.setShader(null);
            c.drawText(fit(title, pSmall, 270 * u), r.left + 18 * u, Theme.base(pSmall, r.top + 22 * u), pSmall);
            float gx0 = r.left + 300 * u, gx1 = r.right - 16 * u, gy0 = r.top + 12 * u, gy1 = r.bottom - 12 * u;
            // range over all series
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            int[] counts = new int[ids.length];
            for (int s = 0; s < ids.length; s++) {
                Param p = find(ids[s]);
                if (p == null) continue;
                float[] dst = s == 0 ? hv : hv2;
                counts[s] = p.history(since, ht, dst);
                for (int i = 0; i < counts[s]; i++) { float v = isSpeed(p.id) ? dst[i] * .621371f : dst[i]; lo = Math.min(lo, v); hi = Math.max(hi, v); }
            }
            float[] rg = range(ids[0], lo, hi);
            lo = rg[0]; hi = rg[1];
            pRule.setStrokeWidth(1); pRule.setColor(0x22FFFFFF);
            pUnit.setTextSize(18.4f * u); pUnit.setColor(Theme.GREY); pUnit.setTextAlign(Paint.Align.RIGHT);
            for (int g = 0; g <= 2; g++) {
                float gv = lo + (hi - lo) * g / 2f, yy = gy1 - (gv - lo) / (hi - lo) * (gy1 - gy0);
                c.drawLine(gx0, yy, gx1, yy, pRule);
                c.drawText(nice(gv, hi - lo), gx0 - 8 * u, Theme.base(pUnit, yy), pUnit);
            }
            pUnit.setTextAlign(Paint.Align.LEFT);
            pRule.setColor(0x12FFFFFF);
            for (int g = 0; g <= 6; g++) { float xx = gx0 + g * (gx1 - gx0) / 6; c.drawLine(xx, gy0, xx, gy1, pRule); }
            float ly = r.top + 54 * u;
            for (int s = 0; s < ids.length; s++) {
                Param p = find(ids[s]);
                if (p == null) continue;
                int col = SERIES_COL[s % 2];
                // history again (hv2 may have been overwritten by the range pass for s == 0? no: s 0 → hv, s 1 → hv2)
                float[] src = s == 0 ? hv : hv2;
                int nS = p.history(since, ht, src);
                path.reset();
                for (int i = 0; i < nS; i++) {
                    float v = isSpeed(p.id) ? src[i] * .621371f : src[i];
                    float x = gx0 + (ht[i] - since) / 60000f * (gx1 - gx0), y = gy1 - (Math.max(lo, Math.min(hi, v)) - lo) / (hi - lo) * (gy1 - gy0);
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                pLine.setColor(col); pLine.setStrokeWidth(2.5f * u); pLine.setStrokeCap(Paint.Cap.ROUND);
                c.drawPath(path, pLine);
                pFill.setShader(null); pFill.setColor(col);
                c.drawRoundRect(r.left + 18 * u, ly - 3 * u, r.left + 34 * u, ly + 3 * u, 2, 2, pFill);
                pLabel.setTextSize(20.7f * u); pLabel.setShader(null); pLabel.setColor(Theme.SUB);
                c.drawText(ids.length > 1 ? "bank " + (s + 1) : "now", r.left + 42 * u, Theme.base(pLabel, ly), pLabel);
                pVal.setTextSize(25.3f * u); pVal.setStyle(Paint.Style.FILL); Theme.grad(pVal, ly, Theme.top(), Theme.bot()); pVal.setTextAlign(Paint.Align.RIGHT);
                String t = fresh(p) ? (isSpeed(p.id) ? String.valueOf(Math.round(shown(p))) : p.text) + " " + shownUnit(p) : "—";
                if (p.id.equals("110A") && engineStopped()) t = "—";
                c.drawText(t, r.left + 280 * u, Theme.base(pVal, ly), pVal);
                pVal.setTextAlign(Paint.Align.LEFT);
                ly += 28 * u;
            }
        }
    }

    private static String pairName(Param p) {
        String n = p.name.replace(" bank 1", "").replace(" b1", "").replace("Air/Fuel Alpha", "A/F alpha").replace("NB Sensor 1", "Front O2").replace("NB Sensor 2", "Rear O2");
        return n;
    }

    private static float[] range(String id, float lo, float hi) {
        float[] fixed;
        switch (id) {
            case "1123": case "1124": case "1125": case "1126": fixed = new float[] {85, 115}; break;
            case "1118": case "1119": case "111A": case "111B": fixed = new float[] {0, 1}; break;
            case "110A": fixed = new float[] {0, 50}; break;
            case "1101": fixed = new float[] {40, 120}; break;
            case "1201": fixed = new float[] {0, 3000}; break;
            default: fixed = null;
        }
        if (fixed != null) {
            if (hi > fixed[1] && hi != -Float.MAX_VALUE) fixed[1] = hi * 1.1f;
            if (lo < fixed[0] && lo != Float.MAX_VALUE) fixed[0] = lo - Math.abs(lo) * .1f;
            return fixed;
        }
        if (lo == Float.MAX_VALUE) return new float[] {0, 1};
        float pad = Math.max((hi - lo) * .15f, Math.abs(hi) * .05f + .01f);
        return new float[] {lo - pad, hi + pad};
    }

    private static String nice(float v, float span) {
        if (span >= 50) return String.valueOf(Math.round(v));
        if (span >= 5) return Theme.num(v, 0);
        return Theme.num(v, span >= .5 ? 1 : 2);
    }

    // ---------------------------------------------------------------- FUELLING

    private static final String[][] FUEL_ROWS = {
            {"A/F alpha (live)", "1123", "1124", "85", "115", "100"},
            {"A/F alpha (learned)", "1125", "1126", "85", "115", "100"},
            {"Front O2 range 10 s", "1118", "1119", "0", "1", "R"},
            {"Rear O2 (catalyst)", "111A", "111B", "0", "1", ""},
            {"Injector time", "1206", "1207", "0", "5", ""},
            {"Intake cam advance", "1135", "1163", "-10", "40", "0"}};

    private void fuelling(Canvas c, float top, float bot) {
        rWell.set(xm, top, W - xm, bot);
        Theme.well(c, rWell);
        float c1 = W * .45f, c2 = W * .76f;
        pSmall.setTextSize(29.9f * u); pSmall.setColor(Theme.glyph()); pSmall.setShader(null); pSmall.setTextAlign(Paint.Align.CENTER);
        c.drawText("BANK 1", c1, Theme.base(pSmall, top + 28 * u), pSmall);
        c.drawText("BANK 2", c2, Theme.base(pSmall, top + 28 * u), pSmall);
        pSmall.setTextAlign(Paint.Align.LEFT);
        float rh = (bot - top - 70 * u) / FUEL_ROWS.length, y = top + 60 * u + rh / 2;
        long since = System.currentTimeMillis() - 10000;
        for (int i = 0; i < FUEL_ROWS.length; i++) {
            String[] row = FUEL_ROWS[i];
            if (i > 0) { pRule.setColor(0x1AFFFFFF); pRule.setStrokeWidth(1); c.drawLine(xm + 16 * u, y - rh / 2, W - xm - 16 * u, y - rh / 2, pRule); }
            pLabel.setTextSize(27.6f * u); Theme.grad(pLabel, y, Theme.READ_TOP, Theme.READ_BOT);
            c.save(); c.scale(1, 1.15f, 0, y); c.drawText(row[0], xm + 24 * u, Theme.base(pLabel, y), pLabel); c.restore();
            pLabel.setShader(null);
            float lo = Float.parseFloat(row[3]), hi = Float.parseFloat(row[4]);
            for (int b = 0; b < 2; b++) {
                Param p = find(row[1 + b]);
                float cx = b == 0 ? c1 : c2, bw = 180 * u, bx0 = cx - bw / 2 - 40 * u, bx1 = bx0 + bw;
                tmp.set(bx0, y - 9 * u, bx1, y + 9 * u);
                pFill.setShader(null); pFill.setColor(0xFF1E1E22); c.drawRoundRect(tmp, 4 * u, 4 * u, pFill);
                pEdge.setStyle(Paint.Style.STROKE); pEdge.setStrokeWidth(1); pEdge.setColor(0xFF3A3A40); c.drawRoundRect(tmp, 4 * u, 4 * u, pEdge);
                String text = "—";
                if (fresh(p)) {
                    pFill.setColor(0xFFFF8E3A);
                    if (row[5].equals("R")) {
                        int n = p.history(since, ht, hv);
                        float mn = 9, mx = -9;
                        for (int k = 0; k < n; k++) { mn = Math.min(mn, hv[k]); mx = Math.max(mx, hv[k]); }
                        if (n > 0) {
                            c.drawRect(xpos(mn, lo, hi, bx0, bx1), y - 6 * u, Math.max(xpos(mx, lo, hi, bx0, bx1), xpos(mn, lo, hi, bx0, bx1) + 2 * u), y + 6 * u, pFill);
                            text = String.format(Locale.UK, "%.1f–%.1f", mn, mx);
                        }
                    } else if (!row[5].isEmpty()) {
                        float ctr = Float.parseFloat(row[5]), xc = xpos(ctr, lo, hi, bx0, bx1), xv = xpos(p.value, lo, hi, bx0, bx1);
                        c.drawRect(Math.min(xc, xv), y - 6 * u, Math.max(xc, xv) + 1, y + 6 * u, pFill);
                        pRule.setColor(0xFFF2F2EE); pRule.setStrokeWidth(2 * u); c.drawLine(xc, y - 13 * u, xc, y + 13 * u, pRule);
                        text = p.text + p.unit;
                    } else {
                        c.drawRect(bx0 + 3 * u, y - 6 * u, xpos(p.value, lo, hi, bx0, bx1), y + 6 * u, pFill);
                        text = p.text + p.unit;
                    }
                }
                pVal.setTextSize(32.2f * u); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.6f * u);
                Theme.grad(pVal, y, Theme.top(), Theme.bot()); pVal.setTextAlign(Paint.Align.RIGHT);
                c.drawText(text, cx + bw / 2 + 66 * u, Theme.base(pVal, y), pVal);
                pVal.setTextAlign(Paint.Align.LEFT); pVal.setStyle(Paint.Style.FILL);
            }
            y += rh;
        }
    }

    private static float xpos(float v, float lo, float hi, float x0, float x1) { return x0 + (Math.max(lo, Math.min(hi, v)) - lo) / (hi - lo) * (x1 - x0); }

    String fuelSummary() {
        Param a1 = find("1123"), a2 = find("1124"), l1 = find("1125"), l2 = find("1126");
        if (!fresh(a1) || !fresh(a2)) return running ? "Waiting for fuelling readings…" : "Tap the red light to connect";
        float d = Math.abs(a1.value - a2.value);
        if (fresh(l1) && fresh(l2)) d = Math.max(d, Math.abs(l1.value - l2.value));
        boolean centred = Math.abs(a1.value - 100) <= 6 && Math.abs(a2.value - 100) <= 6;
        return String.format(Locale.UK, "Banks within %.0f %% · %s", d, centred ? "centred" : "check fuelling");
    }

    // ---------------------------------------------------------------- IDLE

    private float idleAvg, idleSwing; private int idleDips, idleN;

    private void idleStats() {
        Param p = rpm();
        idleN = p == null ? 0 : p.history(System.currentTimeMillis() - 120000, ht, hv);
        if (idleN < 5) { idleAvg = 0; idleSwing = 0; idleDips = 0; return; }
        double s = 0; for (int i = 0; i < idleN; i++) s += hv[i];
        idleAvg = (float) (s / idleN);
        float[] sorted = Arrays.copyOf(hv, idleN); Arrays.sort(sorted);
        idleSwing = (sorted[(int) (idleN * .95f)] - sorted[(int) (idleN * .05f)]) / 2f;
        idleDips = 0; boolean in = false;
        for (int i = 0; i < idleN; i++) { boolean d = hv[i] < idleAvg - 50; if (d && !in) idleDips++; in = d; }
    }

    String idleSummary() {
        idleStats();
        if (idleN < 5) return running ? "Collecting idle readings…" : "Tap the red light to connect";
        if (idleAvg > 1100) return "Engine not at idle";
        return (idleSwing < 30 && idleDips == 0 ? "Steady" : idleDips > 2 || idleSwing > 60 ? "Uneven" : "Mostly steady")
                + " · " + idleDips + (idleDips == 1 ? " dip" : " dips") + " in 2 min";
    }

    private void idle(Canvas c, float top, float bot) {
        idleStats();
        float lw = 330 * u;
        rWell.set(xm, top, xm + lw, bot);
        Theme.well(c, rWell);
        pSmall.setTextSize(27.6f * u); pSmall.setColor(Theme.glyph()); pSmall.setShader(null);
        c.drawText("ENGINE RPM", xm + 20 * u, Theme.base(pSmall, top + 28 * u), pSmall);
        Param p = rpm();
        String big = fresh(p) ? String.valueOf(Math.round(p.value)) : "—";
        pVal.setTextSize(120 * u); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(1.6f * u);
        Theme.grad(pVal, top + 120 * u, Theme.top(), Theme.bot()); Theme.headerShadow(pVal); pVal.setTextAlign(Paint.Align.CENTER);
        c.drawText(big, xm + lw / 2, Theme.base(pVal, top + 120 * u), pVal);
        pVal.clearShadowLayer(); pVal.setStyle(Paint.Style.FILL); pVal.setTextAlign(Paint.Align.LEFT);
        pUnit.setTextSize(25.3f * u); pUnit.setColor(Theme.SUB); pUnit.setTextAlign(Paint.Align.CENTER);
        float rps = idleN > 1 ? idleN / Math.max(1f, (ht[idleN - 1] - ht[0]) / 1000f) : 0;
        c.drawText(rps > 0 ? "rpm · " + Theme.num(rps, 1) + " readings/s" : "rpm", xm + lw / 2, Theme.base(pUnit, top + 196 * u), pUnit);
        pUnit.setTextAlign(Paint.Align.LEFT);
        Param tm = find("110A"), maf = find("1209"), ld = find("1117");
        String[][] stats = {
                {"Average", idleN >= 5 ? Math.round(idleAvg) + " rpm" : "—"},
                {"Swing", idleN >= 5 ? "± " + Math.round(idleSwing) + " rpm" : "—"},
                {"Dips > 50 rpm", idleN >= 5 ? String.valueOf(idleDips) : "—"},
                {"Timing", fresh(tm) && !engineStopped() ? tm.text + "°" : "—"},
                {"Air flow", fresh(maf) ? maf.text + " g/s" : "—"},
                {"Load", fresh(ld) ? ld.text + " %" : "—"}};
        float y = top + 240 * u;
        for (String[] s : stats) {
            pLabel.setTextSize(27.6f * u); pLabel.setShader(null); pLabel.setColor(Theme.SUB);
            c.drawText(s[0], xm + 24 * u, Theme.base(pLabel, y), pLabel);
            pVal.setTextSize(29.9f * u); Theme.grad(pVal, y, Theme.READ_TOP, Theme.READ_BOT); pVal.setTextAlign(Paint.Align.RIGHT);
            c.drawText(s[1], xm + lw - 24 * u, Theme.base(pVal, y), pVal);
            pVal.setTextAlign(Paint.Align.LEFT);
            y += 32 * u;
        }
        // graph
        float gx0 = xm + lw + 16 * u, gx1 = W - xm, gbot = top + 300 * u;
        rWell.set(gx0, top, gx1, gbot);
        Theme.well(c, rWell);
        pSmall.setTextSize(27.6f * u);
        c.drawText("LAST 2 MINUTES", gx0 + 20 * u, Theme.base(pSmall, top + 26 * u), pSmall);
        float px0 = gx0 + 70 * u, px1 = gx1 - 16 * u, py0 = top + 50 * u, py1 = gbot - 16 * u;
        float centre = idleN >= 5 ? idleAvg : 720, lo = centre - 125, hi = centre + 125;
        if (idleN >= 5) { float mx = 0, mn = 99999; for (int i = 0; i < idleN; i++) { mx = Math.max(mx, hv[i]); mn = Math.min(mn, hv[i]); } lo = Math.min(lo, mn - 20); hi = Math.max(hi, mx + 20); }
        pRule.setStrokeWidth(1); pRule.setColor(0x22FFFFFF);
        pUnit.setTextSize(18.4f * u); pUnit.setColor(Theme.GREY); pUnit.setTextAlign(Paint.Align.RIGHT);
        float step = (hi - lo) > 600 ? 200 : (hi - lo) > 300 ? 100 : 50;
        for (float g = (float) Math.ceil(lo / step) * step; g <= hi; g += step) {
            float yy = py1 - (g - lo) / (hi - lo) * (py1 - py0);
            c.drawLine(px0, yy, px1, yy, pRule);
            c.drawText(String.valueOf(Math.round(g)), px0 - 8 * u, Theme.base(pUnit, yy), pUnit);
        }
        pUnit.setTextAlign(Paint.Align.LEFT);
        if (idleN >= 5) {
            float yb0 = py1 - (idleAvg + 25 - lo) / (hi - lo) * (py1 - py0), yb1 = py1 - (idleAvg - 25 - lo) / (hi - lo) * (py1 - py0);
            pFill.setShader(null); pFill.setColor(0x287CE08A); c.drawRect(px0, yb0, px1, yb1, pFill);
            long since = System.currentTimeMillis() - 120000;
            path.reset();
            for (int i = 0; i < idleN; i++) {
                float x = px0 + (ht[i] - since) / 120000f * (px1 - px0), yy = py1 - (hv[i] - lo) / (hi - lo) * (py1 - py0);
                if (i == 0) path.moveTo(x, yy); else path.lineTo(x, yy);
            }
            pLine.setColor(0xFFFF8E3A); pLine.setStrokeWidth(2.5f * u);
            c.drawPath(path, pLine);
        }
        // plates
        float py = gbot + 16 * u, ph = (bot - py - 10 * u) / 2, mid = gx0 + (gx1 - gx0) / 2;
        idleRects[0].set(gx0, py, mid - 6 * u, py + ph);
        idleRects[1].set(mid + 6 * u, py, gx1, py + ph);
        idleRects[2].set(gx0, py + ph + 10 * u, mid - 6 * u, bot);
        idleRects[3].set(mid + 6 * u, py + ph + 10 * u, gx1, bot);
        String[][] pl = {{"IDLE LEARN", iavlSub}, {"IDLE ADJUST", "After the NDS capture"}, {"A/C ON TEST", acSub}, {"MARK", markSub}};
        for (int i = 0; i < 4; i++) plateWithSub(c, idleRects[i], pl[i][0], pl[i][1], pressedIdle == i, i == 1);
    }

    private void plateWithSub(Canvas c, RectF r, String label, String sub, boolean gold, boolean dim) {
        Theme.plate(c, r, gold);
        float h = r.height();
        pBtn.setTextSize(.36f * h); pBtn.setLetterSpacing(.04f);
        if (gold) { pBtn.setShader(null); pBtn.setColor(Theme.TXT_DARK); pBtn.clearShadowLayer(); }
        else if (dim) { pBtn.setShader(null); pBtn.setColor(0xFF8A8A8A); pBtn.clearShadowLayer(); }
        else { Theme.grad(pBtn, r.top + .38f * h, Theme.top(), Theme.bot()); Theme.buttonShadow(pBtn); }
        Theme.tall(c, fit(label, pBtn, r.width() - 40 * u), r.left + 20 * u, r.top + .38f * h, pBtn);
        pBtn.clearShadowLayer(); pBtn.setShader(null); pBtn.setLetterSpacing(0);
        pLabel.setTextSize(.25f * h); pLabel.setShader(null); pLabel.setColor(gold ? 0xFF3A2A10 : dim ? 0xFF6A6A6A : Theme.SUB);
        c.drawText(fit(sub, pLabel, r.width() - 40 * u), r.left + 20 * u, Theme.base(pLabel, r.top + .76f * h), pLabel);
    }

    // ---------------------------------------------------------------- CONNECTION

    private static final String[] STEP_NAMES = {"Wi-Fi", "Dongle", "ECU wake", "ECU ID"};

    private void connectionPage(Canvas c, float top, float bot) {
        float lx1 = xm + Math.max(380 * u, (W - 2 * xm) * .40f);
        connection(c, new RectF(xm, top, lx1, bot));
        RectF r = new RectF(lx1 + 24 * u, top, W - xm, bot);
        Theme.well(c, r);
        pSmall.setTextSize(29.9f * u); pSmall.setColor(Theme.glyph()); pSmall.setShader(null);
        c.drawText("ECU AND DONGLE", r.left + 20 * u, Theme.base(pSmall, r.top + 30 * u), pSmall);
        float y = r.top + 74 * u, rh = Math.min(42 * u, (r.height() - 80 * u) / Math.max(1, info.size()));
        for (String[] kv : info) {
            pLabel.setTextSize(25.3f * u); pLabel.setShader(null); pLabel.setColor(Theme.SUB);
            c.drawText(kv[0], r.left + 24 * u, Theme.base(pLabel, y), pLabel);
            pVal.setTextSize(27.6f * u); pVal.setStyle(Paint.Style.FILL); Theme.grad(pVal, y, Theme.READ_TOP, Theme.READ_BOT);
            c.drawText(fit(kv[1], pVal, r.right - (r.left + 220 * u) - 16 * u), r.left + 220 * u, Theme.base(pVal, y), pVal);
            y += rh;
        }
    }

    private void connection(Canvas c, RectF r) {
        Theme.well(c, r);
        pSmall.setTextSize(29.9f * u); pSmall.setShader(null); pSmall.setColor(Theme.glyph()); pSmall.clearShadowLayer();
        c.drawText("CONNECTION", r.left + 20 * u, Theme.base(pSmall, r.top + 30 * u), pSmall);
        float rowH = (r.height() - 60 * u) / 5f;
        float y = r.top + 60 * u + rowH / 2;
        float maxW = r.right - (r.left + 66 * u) - 14 * u;
        for (int i = 0; i < 4; i++) {
            int st = stepState[i];
            float mx = r.left + 38 * u;
            if (st == ObdSession.S_OK) Theme.tick(c, mx, y, 30 * u, Theme.GREEN);
            else if (st == ObdSession.S_FAIL) Theme.cross(c, mx, y, 30 * u, Theme.RED);
            else if (st == ObdSession.S_WORKING) Theme.dot(c, mx, y, 7 * u * (.75f + .25f * pulse()), Theme.glyph());
            else Theme.dot(c, mx, y, 4 * u, 0xFF55555A);
            pLabel.setTextSize(27.6f * u); pLabel.setShader(null); pLabel.setColor(Theme.SUB);
            c.drawText(STEP_NAMES[i], r.left + 66 * u, Theme.base(pLabel, y - 15 * u), pLabel);
            pVal.setTextSize(32.2f * u); Theme.grad(pVal, y + 15 * u, Theme.READ_TOP, Theme.READ_BOT); pVal.clearShadowLayer();
            pVal.setStyle(Paint.Style.FILL);
            String st0 = stepText[i] == null || stepText[i].isEmpty() ? (i == 0 && !running ? (seenText.isEmpty() ? "Tap the red light" : seenText) : "") : stepText[i];
            c.drawText(fit(st0, pVal, maxW), r.left + 66 * u, Theme.base(pVal, y + 15 * u), pVal);
            y += rowH;
        }
        tmp.set(r.left + 20 * u, y - 18 * u, r.left + 56 * u, y + 18 * u);
        Theme.back(c, tmp, Theme.glyph());
        pLabel.setColor(Theme.SUB);
        c.drawText("On STOP", r.left + 66 * u, Theme.base(pLabel, y - 15 * u), pLabel);
        Theme.grad(pVal, y + 15 * u, Theme.READ_TOP, Theme.READ_BOT);
        c.drawText(fit(backTo.isEmpty() ? "Wi-Fi stays as it is" : "Back to " + backTo, pVal, maxW), r.left + 66 * u, Theme.base(pVal, y + 15 * u), pVal);
        if (stepState[2] == ObdSession.S_WORKING || stepState[1] == ObdSession.S_WORKING || stepState[0] == ObdSession.S_WORKING) postInvalidateDelayed(100);
    }

    private float pulse() { return (float) (.5 + .5 * Math.sin(SystemClock.uptimeMillis() / 160.0)); }

    // ---------------------------------------------------------------- ALL DATA

    private final List<Param> order = new ArrayList<>();
    private static final Param HEAD_NOT_USED = new Param("", 1, "", "", 0, 1, 0, ""), HEAD_NO_REPLY = new Param("", 1, "", "", 0, 1, 0, "");

    private void data(Canvas c, RectF r) {
        Theme.well(c, r);
        pSmall.setTextSize(29.9f * u); pSmall.setColor(Theme.glyph()); pSmall.setShader(null);
        int ok = 0;
        for (Param p : table) if (p.state == Param.OK) ok++;
        String head = table.length == 0 ? "LIVE DATA" : "LIVE DATA · " + tableName.toUpperCase(Locale.UK) + " · " + ok + " / " + table.length;
        c.drawText(head, r.left + 20 * u, Theme.base(pSmall, r.top + 30 * u), pSmall);
        float listTop = r.top + 56 * u, listBot = r.bottom - 8 * u;
        if (table.length == 0) {
            pLabel.setTextSize(30 * u); pLabel.setColor(Theme.SUB); pLabel.setShader(null); pLabel.setTextAlign(Paint.Align.CENTER);
            c.drawText(running ? "Waiting for the engine ECU…" : "Not connected · tap the red light to start", r.centerX(), Theme.base(pLabel, r.centerY()), pLabel);
            pLabel.setTextAlign(Paint.Align.LEFT);
            return;
        }
        order.clear();
        for (Param p : table) if (p.state == Param.OK) order.add(p);
        for (Param p : table) if (p.state == Param.UNTESTED) order.add(p);
        boolean sect = false;
        for (Param p : table) if (p.state == Param.NOT_USED) { if (!sect) { order.add(HEAD_NOT_USED); sect = true; } order.add(p); }
        sect = false;
        for (Param p : table) if (p.state == Param.NO_REPLY || p.state == Param.REFUSED) { if (!sect) { order.add(HEAD_NO_REPLY); sect = true; } order.add(p); }
        float rowH = 49 * u;
        maxScroll = Math.max(0, order.size() * rowH - (listBot - listTop));
        if (scroll > maxScroll) scroll = maxScroll;
        c.save();
        c.clipRect(r.left + 2 * u, listTop, r.right - 2 * u, listBot);
        int first = (int) (scroll / rowH);
        float vx = r.right - 150 * u;
        pLabel.setTextSize(32.2f * u);
        pUnit.setTextSize(27.6f * u);
        for (int i = first; i < order.size(); i++) {
            float y0 = listTop + i * rowH - scroll;
            if (y0 > listBot) break;
            float cy = y0 + rowH / 2;
            Param p = order.get(i);
            pRule.setColor(0x1AFFFFFF); pRule.setStrokeWidth(1);
            if (p == HEAD_NOT_USED || p == HEAD_NO_REPLY) {
                pSmall.setTextSize(25.3f * u); pSmall.setShader(null); pSmall.setColor(Theme.glyph());
                c.drawText(p == HEAD_NOT_USED ? "NOT USED BY THIS ECU" : "NO REPLY / REFUSED", r.left + 24 * u, Theme.base(pSmall, cy + 6 * u), pSmall);
                pRule.setColor(Theme.rule()); c.drawLine(r.left + 16 * u, y0 + 6 * u, r.right - 16 * u, y0 + 6 * u, pRule);
                continue;
            }
            if (i > 0) c.drawLine(r.left + 16 * u, y0, r.right - 16 * u, y0, pRule);
            boolean good = p.state == Param.OK;
            Theme.grad(pLabel, cy, good ? Theme.READ_TOP : Theme.GREY, good ? Theme.READ_BOT : 0xFF6A6A6A);
            c.save(); c.scale(1f, 1.15f, 0, cy);
            c.drawText(fit(p.name, pLabel, vx - 140 * u - (r.left + 24 * u)), r.left + 24 * u, Theme.base(pLabel, cy), pLabel);
            c.restore();
            pLabel.setShader(null);
            pVal.setTextSize(36 * u); pVal.setStyle(Paint.Style.FILL_AND_STROKE); pVal.setStrokeWidth(.6f * u); pVal.setTextAlign(Paint.Align.RIGHT);
            if (good) {
                boolean blank = p.reads == 0 || (p.id.equals("110A") && engineStopped());
                Theme.grad(pVal, cy, Theme.top(), Theme.bot());
                c.drawText(blank ? "—" : p.text, vx, Theme.base(pVal, cy), pVal);
                pUnit.setColor(Theme.SUB);
                c.drawText(p.unit, vx + 12 * u, Theme.base(pUnit, cy), pUnit);
            } else if (p.state == Param.NOT_USED) {
                pVal.setShader(null); pVal.setColor(0xFF6A6A6A);
                c.drawText(p.reads > 0 ? p.text : "—", vx, Theme.base(pVal, cy), pVal);
                pUnit.setColor(Theme.GREY);
                c.drawText(p.why.startsWith("always") ? "always 0" : "wrong scale", vx + 12 * u, Theme.base(pUnit, cy), pUnit);
            } else {
                pUnit.setColor(Theme.GREY);
                String s = p.state == Param.UNTESTED ? (running ? "checking…" : "") : p.state == Param.REFUSED ? "refused" : "no reply";
                c.drawText(s, vx + 12 * u, Theme.base(pUnit, cy), pUnit);
            }
            pVal.setTextAlign(Paint.Align.LEFT); pVal.setStyle(Paint.Style.FILL);
        }
        c.restore();
        if (maxScroll > 0) {
            float track = listBot - listTop, bh = Math.max(30 * u, track * track / (track + maxScroll));
            float by = listTop + (track - bh) * (scroll / maxScroll);
            pFill.setShader(null); pFill.setColor(Theme.glyph()); pFill.setAlpha(150);
            c.drawRoundRect(r.right - 9 * u, by, r.right - 4 * u, by + bh, 3 * u, 3 * u, pFill);
            pFill.setAlpha(255);
        }
    }

    // ---------------------------------------------------------------- hint bar

    private void hintBar(Canvas c) {
        float y0 = 575 * u, y1 = y0 + 125 * u;
        rBar.set(xm, y0, W - xm, y1);
        Theme.bar(c, rBar);
        float cy = rBar.centerY();
        float bh = Math.min(125 * u - 20 * u, 80 * u);
        // Japanese far left, then the text; buttons on the right ending … LED · cog/back · ▲ · ▼ (arrows furthest right)
        pBar.setTextSize(40 * u); pBar.setShader(null); pBar.setColor(Theme.TXT_DARK);
        pBar.setStyle(Paint.Style.FILL_AND_STROKE); pBar.setStrokeWidth(1.2f * u);
        float x = rBar.left + 24 * u;
        x += Theme.jp(c, PAGE_JP[page], x, cy, pBar);
        pFill.setShader(null); pFill.setColor(0xFF96621E);
        c.drawRect(x + 17 * u, y0 + 26 * u, x + 20 * u, y1 - 26 * u, pFill);
        float tx = x + 38 * u;
        int[] main;
        switch (page) {
            case P_TRIP: main = tripTab == Trips.T1 || tripTab == Trips.T2 ? new int[] {B_RESET} : new int[0]; break;
            case P_DATA: main = new int[] {B_LOG}; break;
            case P_CONN: main = new int[] {B_HOME, B_TRIP, B_GAUGES}; break;
            case P_SNOW: main = new int[] {B_DEMO}; break;   // compact shortcuts: DASH, TRIP, gauges (dial icon)
            default: main = new int[0];
        }
        // right-hand group: CONNECTION … LED ▲ ▼ · DASH 1 LED ✕ cog ▲ ▼ · others LED back ▲ ▼
        int[] tail = page == P_CONN ? new int[] {B_LED, B_EXIT, B_UP, B_DOWN}
                : page == P_DASH ? new int[] {B_LED, B_EXIT, B_COG, B_UP, B_DOWN} : page == P_SNOW ? new int[] {B_LED, B_BACK} : new int[] {B_LED, B_BACK, B_UP, B_DOWN};
        int[] ids = new int[main.length + tail.length];
        System.arraycopy(main, 0, ids, 0, main.length);
        System.arraycopy(tail, 0, ids, main.length, tail.length);
        float tw = main.length >= 3 ? 150 * u : main.length >= 2 ? 170 * u : 190 * u;
        float bx = rBar.right - 12 * u;
        btnCount = ids.length;
        for (int k = ids.length - 1; k >= 0; k--) {
            int id = ids[k];
            float w = id == B_HOME || id == B_GAUGES || id == B_TRIP ? 112 * u : id == B_LOG || id == B_RESET || id == B_DEMO ? tw : id == B_LED || id == B_EXIT ? 60 * u : bh;
            btnRect[k].set(bx - w, cy - bh / 2, bx, cy + bh / 2);
            btnId[k] = id;
            bx -= w + 8 * u;
        }
        String text;
        text = page == P_SNOW ? snowText :
                page == P_FUEL ? fuelSummary() : page == P_IDLE ? idleSummary() : page == P_TRENDS ? "Trends · Last 60 s · tap one to change"
                : page == P_GAUGES ? "Gauges · tap one to change"
                : page == P_TRIP ? tripBarText()
                : page == P_SWITCH ? (running ? "Switches · " + switchesOn() + " on · flick one, its light follows" : "Switches · Tap the red light, then flick a switch")
                : page == P_DASH ? "Dash 1 / 2 · " + barText : page == P_DASH2 ? "Dash 2 / 2 · " + barText
                : page == P_CONN && running && barText.startsWith("Live") ? barText + " · green light stops" : barText;
        // two lines: the first part bold, the rest underneath
        int cut = text.indexOf(" · ");
        float room = bx - 8 * u - tx;
        if (cut > 0) {
            String l1 = text.substring(0, cut), l2 = text.substring(cut + 3);
            pBar.setTextSize(38 * u); pBar.setStrokeWidth(1.0f * u);
            c.drawText(fit(l1, pBar, room), tx, Theme.base(pBar, cy - 21 * u), pBar);
            pBar.setTextSize(31 * u); pBar.setStyle(Paint.Style.FILL); pBar.setColor(0xFF3A2810);
            c.drawText(fit(l2, pBar, room), tx, Theme.base(pBar, cy + 23 * u), pBar);
            pBar.setColor(Theme.TXT_DARK);
        } else {
            pBar.setTextSize(40 * u); pBar.setStrokeWidth(1.0f * u);
            c.drawText(fit(text, pBar, room), tx, Theme.base(pBar, cy), pBar);
        }
        pBar.setStyle(Paint.Style.FILL_AND_STROKE);
        for (int k = 0; k < btnCount; k++) {
            RectF r = btnRect[k];
            int id = btnId[k];
            boolean down = pressedBtn == k;
            if (id == B_COG) { Theme.plate(c, r, down); Theme.cog(c, r, down ? Theme.TXT_DARK : Theme.glyph()); }
            else if (id == B_LED) { Theme.plate(c, r, down); led(c, r, TripFeed.connected ? 2 : running ? 1 : seen == 1 ? 3 : 0); }
            else if (id == B_EXIT) { Theme.plate(c, r, down); cross(c, r, down ? Theme.TXT_DARK : Theme.glyph()); }
            else if (id == B_GAUGES) { Theme.plate(c, r, down); dials(c, r, down ? Theme.TXT_DARK : Theme.glyph()); }
            else if (id == B_HOME || id == B_TRIP) {
                Theme.plate(c, r, down);
                pBtn.setTextSize(32 * u); pBtn.setShader(null); pBtn.clearShadowLayer(); pBtn.setLetterSpacing(.04f);
                pBtn.setColor(down ? Theme.TXT_DARK : Theme.glyph()); pBtn.setTextAlign(Paint.Align.CENTER);
                Theme.tall(c, id == B_HOME ? "DASH" : "TRIP", r.centerX(), r.centerY(), pBtn);
                pBtn.setTextAlign(Paint.Align.LEFT); pBtn.setLetterSpacing(0);
            }
            else if (id == B_BACK) { Theme.plate(c, r, down); Theme.back(c, r, down ? Theme.TXT_DARK : Theme.glyph()); }
            else if (id == B_UP || id == B_DOWN) { Theme.plate(c, r, down); arrow(c, r, down ? Theme.TXT_DARK : Theme.glyph(), id == B_UP); }
            else {
                boolean armed = id == B_RESET && System.currentTimeMillis() - resetArmed < 3000;
                String s = id == B_RESET ? (armed ? "SURE?" : "RESET") : id == B_DEMO ? (demo ? "STOP" : "DEMO") : "LOG";
                barButton(c, r, s, down || armed || (id == B_DEMO && demo));
            }
        }
    }

    /** Gauges shortcut: a little speedo and rev counter. */
    private void dials(Canvas c, RectF r, int col) {
        float rad = .27f * r.height(), cy = r.centerY();
        pEdge.setStyle(Paint.Style.STROKE); pEdge.setStrokeCap(Paint.Cap.ROUND);
        for (int k = 0; k < 2; k++) {
            float cx = r.centerX() + (k == 0 ? -1.08f : 1.08f) * rad;
            pEdge.setColor(col); pEdge.setStrokeWidth(3.5f * u);
            tmp.set(cx - rad, cy - rad, cx + rad, cy + rad);
            c.drawArc(tmp, 135, 270, false, pEdge);
            pEdge.setStrokeWidth(2 * u);
            for (int t = 0; t < 5; t++) {
                double a = Math.toRadians(135 + t * 67.5);
                c.drawLine(cx + rad * .72f * (float) Math.cos(a), cy + rad * .72f * (float) Math.sin(a), cx + rad * .95f * (float) Math.cos(a), cy + rad * .95f * (float) Math.sin(a), pEdge);
            }
            double n = Math.toRadians(k == 0 ? 200 : 320);
            pEdge.setColor(0xFFFF3A2A); pEdge.setStrokeWidth(3.5f * u);
            c.drawLine(cx, cy, cx + rad * .8f * (float) Math.cos(n), cy + rad * .8f * (float) Math.sin(n), pEdge);
            pFill.setShader(null); pFill.setColor(col); c.drawCircle(cx, cy, 3 * u, pFill);
        }
        pEdge.setStrokeCap(Paint.Cap.BUTT);
    }

    /** Exit: a plain cross. */
    private void cross(Canvas c, RectF r, int col) {
        float k = .17f * r.height();
        pEdge.setStyle(Paint.Style.STROKE); pEdge.setStrokeWidth(6 * u); pEdge.setColor(col); pEdge.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(r.centerX() - k, r.centerY() - k, r.centerX() + k, r.centerY() + k, pEdge);
        c.drawLine(r.centerX() - k, r.centerY() + k, r.centerX() + k, r.centerY() - k, pEdge);
        pEdge.setStrokeCap(Paint.Cap.BUTT);
    }

    /** Connection light: bright green fading to a darker green rim when connected, red the same way when not. */
    private android.graphics.Shader ledShader; private float ledKey; private int ledState = -1;
    /** state 0 red (not connected / dongle not seen), 1 amber pulsing (connecting), 2 green (live), 3 blue (dongle seen, not connected). */
    private void led(Canvas c, RectF r, int state) {
        float cx = r.centerX(), cy = r.centerY(), rad = .19f * r.height();
        if (ledShader == null || ledKey != cx + cy * 7 || ledState != state) {
            ledKey = cx + cy * 7; ledState = state;
            int[] col = state == 2 ? new int[] {0xFF8CFFA6, 0xFF22C24A, 0xFF0B5A1E} : state == 1 ? new int[] {0xFFFFE08A, 0xFFF0A020, 0xFF6A4006} : state == 3 ? new int[] {0xFF8FD8FF, 0xFF1E8CFF, 0xFF062A6A}
                    : new int[] {0xFFFF9C88, 0xFFE0301E, 0xFF6A0E06};
            ledShader = new android.graphics.RadialGradient(cx - rad * .2f, cy - rad * .25f, rad * 1.15f, col, new float[] {0f, .55f, 1f}, android.graphics.Shader.TileMode.CLAMP);
        }
        int glow = state == 2 ? 0x22C24A : state == 1 ? 0xF0A020 : state == 3 ? 0x1E8CFF : 0xE0301E;
        if (state == 1) { rad *= .9f + .1f * pulse(); postInvalidateDelayed(120); }
        pFill.setShader(null);
        pFill.setColor(0x22000000 | glow); c.drawCircle(cx, cy, rad * 2.0f, pFill);
        pFill.setColor(0x3A000000 | glow); c.drawCircle(cx, cy, rad * 1.55f, pFill);
        pFill.setColor(0xFF1A1A1C); c.drawCircle(cx, cy, rad * 1.22f, pFill);          // bezel
        pFill.setShader(ledShader); c.drawCircle(cx, cy, rad, pFill); pFill.setShader(null);
        pFill.setColor(0xAAFFFFFF); c.drawOval(cx - rad * .5f, cy - rad * .62f, cx - rad * .05f, cy - rad * .25f, pFill);
    }

    private void arrow(Canvas c, RectF r, int col, boolean up) {
        float cx = r.centerX(), cy = r.centerY(), s = .26f * r.height();
        path.reset();
        if (up) { path.moveTo(cx - s, cy + s * .55f); path.lineTo(cx + s, cy + s * .55f); path.lineTo(cx, cy - s * .75f); }
        else { path.moveTo(cx - s, cy - s * .55f); path.lineTo(cx + s, cy - s * .55f); path.lineTo(cx, cy + s * .75f); }
        path.close();
        pFill.setShader(null); pFill.setColor(col);
        c.drawPath(path, pFill);
    }

    private void barButton(Canvas c, RectF r, String s, boolean gold) {
        Theme.plate(c, r, gold);
        pBtn.setTextSize(.48f * r.height()); pBtn.setShader(null); pBtn.setLetterSpacing(.06f); pBtn.clearShadowLayer();
        float tw = pBtn.measureText(s), room = r.width() - 20 * u;
        if (tw > room) pBtn.setTextSize(pBtn.getTextSize() * room / tw);      // GAUGES in a narrow button
        pBtn.setColor(gold ? Theme.TXT_DARK : Theme.glyph());
        pBtn.setTextAlign(Paint.Align.CENTER);
        Theme.tall(c, s, r.centerX(), r.centerY(), pBtn);
        pBtn.setTextAlign(Paint.Align.LEFT); pBtn.setLetterSpacing(0);
    }

    // ---------------------------------------------------------------- pop-ups

    private void popup(Canvas c) {
        pFill.setShader(null); pFill.setColor(0x96000000);
        c.drawRect(0, 0, W, H, pFill);
        // big rows for the PX5: four at a time, ▲ ▼ on the right to scroll the rest (IAVL keeps its whole list)
        float pw = 960 * u, x0 = (W - pw) / 2, y0 = 26 * u;
        float gap = 10 * u;
        int maxVisible = popup == POP_IAVL ? items.size() : 4;
        int visible = Math.min(items.size(), maxVisible);
        boolean arrows = items.size() > visible;
        float avail = H - 26 * u - (14 + 70 + 14 + 44) * u - 12 * u;
        float rowH = Math.min(110 * u, (avail + gap) / Math.max(1, visible) - gap);
        float listH = visible * (rowH + gap) - gap;
        float ph = 14 * u + 70 * u + listH + 14 * u + 44 * u;
        rPanel.set(x0, y0, x0 + pw, y0 + ph);
        pFill.setColor(0xF5080808);
        c.drawRoundRect(rPanel, 14 * u, 14 * u, pFill);
        pEdge.setStyle(Paint.Style.STROKE); pEdge.setStrokeWidth(2 * u); pEdge.setColor(Theme.rule());
        c.drawRoundRect(rPanel, 14 * u, 14 * u, pEdge);
        float cy = y0 + 14 * u + 33 * u;
        pHead.setTextSize(44 * u); Theme.grad(pHead, cy, Theme.top(), Theme.bot()); Theme.headerShadow(pHead);
        c.drawText(popTitle, x0 + 24 * u, Theme.base(pHead, cy), pHead);
        pJp.setTextSize(44 * u); Theme.grad(pJp, cy, Theme.top(), Theme.bot()); Theme.headerShadow(pJp); pJp.setStyle(Paint.Style.FILL_AND_STROKE); pJp.setStrokeWidth(1.4f * u);
        Theme.jp(c, popJp, x0 + 24 * u + pHead.measureText(popTitle) + 18 * u, cy, pJp);
        float ly = y0 + 14 * u + 70 * u;
        rList.set(x0 + 24 * u, ly, x0 + pw - 24 * u - (arrows ? 96 * u : 0), ly + listH);
        if (arrows) {
            float bh2 = (listH - 12 * u) / 2, bx0 = rList.right + 14 * u, bx1 = x0 + pw - 24 * u;
            rPopUp.set(bx0, ly, bx1, ly + bh2); rPopDown.set(bx0, ly + bh2 + 12 * u, bx1, ly + listH);
            for (int k = 0; k < 2; k++) {
                RectF br = k == 0 ? rPopUp : rPopDown;
                boolean dn = pressedPopArrow == k;
                Theme.plate(c, br, dn);
                tmp.set(br.left, br.centerY() - 40 * u, br.right, br.centerY() + 40 * u);
                arrow(c, tmp, dn ? Theme.TXT_DARK : Theme.glyph(), k == 0);
            }
        } else { rPopUp.setEmpty(); rPopDown.setEmpty(); }
        popRowStep = rowH + gap; popVisible = visible;
        maxPopScroll = Math.max(0, items.size() * (rowH + gap) - gap - listH);
        if (popScroll > maxPopScroll) popScroll = maxPopScroll;
        itemRects.clear();
        c.save(); c.clipRect(rList.left - 4 * u, rList.top, rList.right + 8 * u, rList.bottom + 6 * u);
        for (int i = 0; i < items.size(); i++) {
            float t = ly + i * (rowH + gap) - popScroll;
            RectF rr = new RectF(rList.left, t, rList.right, t + rowH);
            itemRects.add(rr);
            if (rr.bottom < rList.top || rr.top > rList.bottom) continue;
            Item it = items.get(i);
            boolean gold = it.gold || pressedItem == i;
            Theme.plate(c, rr, gold);
            pBtn.setTextSize(.38f * rowH); pBtn.setLetterSpacing(.04f);
            if (gold) { pBtn.setShader(null); pBtn.setColor(Theme.TXT_DARK); pBtn.clearShadowLayer(); }
            else { Theme.grad(pBtn, rr.top + .38f * rowH, Theme.top(), Theme.bot()); Theme.buttonShadow(pBtn); }
            float rightW = 0;
            if (!it.right.isEmpty()) {
                pSmall.setTextSize(.32f * rowH); pSmall.setShader(null); pSmall.setColor(gold ? Theme.TXT_DARK : Theme.glyph());
                rightW = pSmall.measureText(it.right) + 24 * u;
                c.drawText(it.right, rr.right - rightW, Theme.base(pSmall, rr.centerY()), pSmall);
            }
            Theme.tall(c, fit(it.label, pBtn, rr.width() - 44 * u - rightW), rr.left + 22 * u, rr.top + (it.sub.isEmpty() ? .5f : .38f) * rowH, pBtn);
            pBtn.clearShadowLayer(); pBtn.setShader(null); pBtn.setLetterSpacing(0);
            if (!it.sub.isEmpty()) {
                pLabel.setTextSize(.27f * rowH); pLabel.setShader(null); pLabel.setColor(gold ? 0xFF3A2A10 : Theme.SUB);
                c.drawText(fit(it.sub, pLabel, rr.width() - 44 * u - rightW), rr.left + 22 * u, Theme.base(pLabel, rr.top + .74f * rowH), pLabel);
            }
        }
        c.restore();
        if (maxPopScroll > 0) {
            float track = listH, bh = Math.max(30 * u, track * track / (track + maxPopScroll)), by = rList.top + (track - bh) * popScroll / maxPopScroll;
            pFill.setColor(Theme.glyph()); c.drawRoundRect(rList.right + 6 * u, by, rList.right + 11 * u, by + bh, 3 * u, 3 * u, pFill);
        }
        pLabel.setTextSize(26 * u); pLabel.setColor(Theme.glyph()); pLabel.setShader(null);
        String foot = popFooter;
        if (arrows) {
            int first = Math.min(items.size(), (int) (popScroll / popRowStep + .5f) + 1), last = Math.min(items.size(), first + visible - 1);
            foot = first + "–" + last + " of " + items.size() + " · arrows for more" + (popFooter.isEmpty() ? "" : " · " + popFooter);
        }
        c.drawText(fit(foot, pLabel, pw - 48 * u), x0 + 24 * u, Theme.base(pLabel, rPanel.bottom - 28 * u), pLabel);
    }

    void showPopup(int which, String title, String jp, List<Item> list, String footer) {
        if (popup != which) popScroll = 0;
        popup = which; popTitle = title; popJp = jp; popFooter = footer;
        items.clear(); items.addAll(list);
        invalidate();
    }

    void closePopup() { popup = POP_NONE; popScroll = 0; invalidate(); }

    // ---------------------------------------------------------------- text fitting

    private static String fit(String s, Paint p, float max) {
        if (s == null) return "";
        if (max <= 0) return "";
        if (p.measureText(s) <= max) return s;
        String key = s + '|' + (int) max + '|' + (int) (p.getTextSize() * 10);
        String r = fitCache.get(key);
        if (r != null) return r;
        float e = p.measureText("…");
        int lo = 0, hi = s.length();                   // longest start that fits, found by halving
        while (lo < hi) { int m = (lo + hi + 1) / 2; if (p.measureText(s, 0, m) + e <= max) lo = m; else hi = m - 1; }
        r = s.substring(0, lo).trim() + "…";
        if (fitCache.size() > 400) fitCache.clear();
        fitCache.put(key, r);
        return r;
    }

    private static final java.util.HashMap<String, String> fitCache = new java.util.HashMap<>();

    // ================================================================= touch

    private int pressedBtn = -1, pressedItem = -1, pressedIdle = -1;
    private float downX, downY, lastY;
    private boolean dragging, holdFired, dragList;

    private final Runnable holdStart = new Runnable() {
        @Override public void run() {
            if (pressedBtn < 0) return;
            int id = btnId[pressedBtn];
            if (id == B_LED && running) { holdFired = true; pressedBtn = -1; invalidate(); host.onButton(B_CANCEL); }   // hold the light: cancel a connect
            else if (id == B_UP || id == B_DOWN) { holdFired = true; pressedBtn = -1; invalidate(); host.onButton(B_PAGES); }
        }
    };

    private boolean swipePage() { return page != P_DATA && page != P_SWITCH && page != P_SNOW; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x; downY = y; lastY = y; dragging = false; holdFired = false; pressedBtn = -1; pressedItem = -1; pressedIdle = -1;
                pressedPopArrow = -1;
                if (popup != POP_NONE) {
                    dragList = rList.contains(x, y);
                    pressedItem = itemAt(x, y);
                    if (rPopUp.contains(x, y)) pressedPopArrow = 0; else if (rPopDown.contains(x, y)) pressedPopArrow = 1;
                } else {
                    dragList = (page == P_DATA || page == P_SWITCH) && rWell.contains(x, y);
                    for (int k = 0; k < btnCount; k++) if (btnRect[k].contains(x, y)) { pressedBtn = k; if (btnId[k] == B_LED || btnId[k] == B_UP || btnId[k] == B_DOWN) postDelayed(holdStart, 650); }
                    if (page == P_IDLE) for (int k = 0; k < 4; k++) if (idleRects[k].contains(x, y)) pressedIdle = k;
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(y - downY) > 12 * u) { dragging = true; pressedItem = -1; pressedIdle = -1; removeCallbacks(holdStart); pressedBtn = -1; }
                if (dragging && dragList) {
                    if (popup != POP_NONE) popScroll = clamp(popScroll - (y - lastY), maxPopScroll);
                    else scroll = clamp(scroll - (y - lastY), maxScroll);
                    invalidate();
                }
                lastY = y;
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(holdStart);
                if (dragging && popup == POP_NONE && !dragList && swipePage() && Math.abs(y - downY) > H * .15f) {
                    setPage(page + (y < downY ? 1 : -1));
                } else if (!dragging && !holdFired) {
                    if (popup != POP_NONE) {
                        int i = itemAt(x, y);
                        if (rPopUp.contains(x, y) || rPopDown.contains(x, y)) {      // page the list a whole screen at a time
                            float step = popRowStep * Math.max(1, popVisible);
                            popScroll = clamp(popScroll + (rPopUp.contains(x, y) ? -step : step), maxPopScroll);
                            popScroll = Math.round(popScroll / popRowStep) * popRowStep;
                            if (popScroll > maxPopScroll) popScroll = maxPopScroll;
                        }
                        else if (i >= 0) host.onItem(popup, i);
                        else if (!rPanel.contains(x, y)) closePopup();
                        pressedPopArrow = -1;
                    } else if (pressedBtn >= 0 && btnRect[pressedBtn].contains(x, y)) {
                        int id = btnId[pressedBtn];
                        if (id == B_RESET) {
                            long t = System.currentTimeMillis();
                            if (t - resetArmed < 3000) { resetArmed = 0; host.onButton(B_RESET); }
                            else { resetArmed = t; postDelayed(new Runnable() { @Override public void run() { invalidate(); } }, 3100); }
                        }
                        else if (id == B_BACK) setPage(page == P_SNOW ? snowReturn : P_DASH);
                        else if (id == B_DEMO) { demo = !demo; demoStart = SystemClock.uptimeMillis(); invalidate(); }
                        else if (id == B_LED) host.onButton(B_LED);         // red: connect · amber: connecting (hold to cancel) · green: stop
                        else if (id == B_HOME) setPage(P_DASH);
                        else if (id == B_GAUGES) setPage(P_GAUGES);
                        else if (id == B_TRIP) setPage(P_TRIP);
                        else if (id == B_UP) setPage(page == 0 ? P_CONN : page - 1);
                        else if (id == B_DOWN) setPage(page == P_CONN ? 0 : page + 1);
                        else host.onButton(id);
                    } else if (pressedIdle >= 0 && idleRects[pressedIdle].contains(x, y)) {
                        host.onIdle(pressedIdle);
                    } else if (page == P_TRIP) {
                        for (int k = 0; k < Trips.N; k++) if (tabRects[k].contains(x, y)) { tripTab = k; resetArmed = 0; host.onTrip(k); break; }
                    } else if (page == P_TRENDS) {
                        for (int k = 0; k < 4; k++) if (strips[k].contains(x, y)) { host.onTrend(k); break; }
                    } else if (page == P_GAUGES) {
                        for (int k = 0; k < 9; k++) if (gaugeRects[k].contains(x, y)) { host.onGauge(k); break; }
                    }
                }
                pressedBtn = -1; pressedItem = -1; pressedIdle = -1;
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(holdStart); pressedBtn = -1; pressedItem = -1; pressedIdle = -1; invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }

    private int itemAt(float x, float y) {
        if (!rList.contains(x, y)) return -1;
        for (int i = 0; i < itemRects.size(); i++) if (itemRects.get(i).contains(x, y)) return i;
        return -1;
    }

    private static float clamp(float v, float max) { return v < 0 ? 0 : (v > max ? max : v); }

    /** Back key: close a pop-up, then go to DASH. */
    boolean back() {
        if (popup != POP_NONE) { closePopup(); return true; }
        if (page == P_SNOW) { setPage(snowReturn); return true; }
        if (page != P_DASH) { setPage(P_DASH); return true; }
        return false;
    }
}
