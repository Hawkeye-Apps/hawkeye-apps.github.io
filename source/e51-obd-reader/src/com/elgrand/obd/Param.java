package com.elgrand.obd;

import java.util.Locale;

/** One Nissan KWP2000 reading: request "22" + id (+ "0401"), reply "62" + id + data. */
final class Param {
    static final int UNTESTED = 0, OK = 1, NO_REPLY = 2, REFUSED = 3, NOT_USED = 4;

    final String id;        // e.g. "1201"
    final int bytes;        // 1 or 2
    final String name;      // long name
    final String shortName;
    final int dp;           // decimal places
    final float scale, offset;
    final String unit;

    volatile int state = UNTESTED;
    volatile float value, min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
    volatile String raw = "";       // last data bytes in hex
    volatile String text = "";      // formatted value
    volatile long when;             // time of last good reading
    volatile int reads;
    volatile String why = "";   // why NOT_USED

    Param(String id, int bytes, String name, String shortName, int dp, float scale, float offset, String unit) {
        this.id = id; this.bytes = bytes; this.name = name; this.shortName = shortName;
        this.dp = dp; this.scale = scale; this.offset = offset; this.unit = unit;
    }

    /** Decode the data hex (after "62"+id). Returns false if too short. */
    boolean decode(String dataHex) {
        if (dataHex.length() < bytes * 2) return false;
        int r;
        try {
            if (bytes == 1) r = Integer.parseInt(dataHex.substring(0, 2), 16);
            else r = Integer.parseInt(dataHex.substring(0, 2), 16) * 256 + Integer.parseInt(dataHex.substring(2, 4), 16);
        } catch (NumberFormatException e) { return false; }
        float v = r * scale + offset;
        value = v;
        if (v < min) min = v;
        if (v > max) max = v;
        raw = dataHex.substring(0, bytes * 2);
        text = fmt(v);
        when = System.currentTimeMillis();
        reads++;
        state = OK;
        push(when, v);
        return true;
    }

    // ---- history for graphs: last HIST samples (time, value)
    static final int HIST = 1500;
    private final long[] ht = new long[HIST];
    private final float[] hv = new float[HIST];
    private int hn, hp;

    private synchronized void push(long t, float v) {
        ht[hp] = t; hv[hp] = v;
        hp = (hp + 1) % HIST;
        if (hn < HIST) hn++;
    }

    /** Copy samples newer than since (ms) into the arrays, oldest first; returns the count. */
    synchronized int history(long since, long[] t, float[] v) {
        int n = 0;
        for (int k = 0; k < hn && n < t.length; k++) {
            int i = (hp - hn + k + HIST) % HIST;
            if (ht[i] >= since) { t[n] = ht[i]; v[n] = hv[i]; n++; }
        }
        return n;
    }

    synchronized void clearHistory() { hn = 0; hp = 0; }

    String fmt(float v) { return num(v, dp); }

    /** Quick fixed-point number (String.format is slow on the PX5). Rounds half away from zero. */
    static String num(float v, int dp) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return "\u2014";
        if (dp < 0) dp = 0;
        if (dp > 4) dp = 4;
        long f = 1; for (int i = 0; i < dp; i++) f *= 10;
        long n = Math.round(Math.abs((double) v) * f);
        StringBuilder b = new StringBuilder(12);
        if (v < 0 && n != 0) b.append('-');
        b.append(n / f);
        if (dp > 0) {
            b.append('.');
            String fr = Long.toString(n % f);
            for (int i = fr.length(); i < dp; i++) b.append('0');
            b.append(fr);
        }
        return b.toString();
    }

    void reset() {
        clearHistory();
        state = UNTESTED; min = Float.MAX_VALUE; max = -Float.MAX_VALUE; raw = ""; text = ""; reads = 0; when = 0;
    }
}
