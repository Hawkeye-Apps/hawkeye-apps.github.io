package com.elgrand.obd;

/**
 * SNOW 雪道 pull-away assist: the Snow switch, throttle, and rear-wheel slip (plain Java; fed from the OBD thread).
 * Slip = how much the car's speed (the rear wheels, via the gearbox) runs ahead of GPS; a sudden jump in car speed
 * that a 2-tonne van can't really do counts as wheelspin too.
 */
final class Snow {
    static final int IDLE = 0, GREEN = 1, AMBER = 2, RED = 3;

    static volatile int swByte = -1; static volatile long tSw;          // 22 1301, bit 1 = Snow switch
    static volatile float pedal = Float.NaN, tps = Float.NaN;          // 120D accelerator pedal V, 120F throttle V
    static volatile long tPedal, tTps, flareUntil, tSlip;
    static volatile float slip = Float.NaN;                            // %
    private static float pLo = .85f, pHi = 3.9f, tLo = .65f, tHi = 3.9f;
    private static float lastKmh = -1; private static long lastT;

    private Snow() { }

    static void feed(String id, float v, long t) {
        if ("1301".equals(id)) { swByte = (int) v; tSw = t; }
        else if ("120D".equals(id)) { pedal = v; tPedal = t; if (v > .2f && v < pLo) pLo = v; if (v > pHi) pHi = v; }
        else if ("120F".equals(id)) { tps = v; tTps = t; if (v > .2f && v < tLo) tLo = v; if (v > tHi) tHi = v; }
        else if ("121A".equals(id)) {
            float k = v * TripFeed.speedFactor;
            if (lastKmh >= 0 && t > lastT && t - lastT < 1500 && k > 3 && (k - lastKmh) * 1000f / (t - lastT) > 14) flareUntil = t + 1500;
            lastKmh = k; lastT = t;
            if (k < 3) { slip = 0; tSlip = t; }
            else if (TripFeed.gpsFresh(t)) {
                float s = Math.max(0, Math.min(99, (k - TripFeed.gpsKmh) / k * 100));
                slip = Float.isNaN(slip) ? s : slip * .6f + s * .4f; tSlip = t;
            }
        }
    }

    static boolean switchOn(long now) { return TripFeed.connected && swByte >= 0 && now - tSw < 4000 && (swByte & 1) != 0; }

    /** Throttle 0–100 % from the pedal (or throttle valve) volts, NaN if neither is reading. */
    static float throttle(long now) {
        if (now - tPedal < 3000 && !Float.isNaN(pedal)) return pct(pedal, pLo, pHi);
        if (now - tTps < 3000 && !Float.isNaN(tps)) return pct(tps, tLo, tHi);
        return Float.NaN;
    }

    private static float pct(float v, float lo, float hi) { return Math.max(0, Math.min(100, (v - lo) / (hi - lo) * 100)); }

    static float slipNow(long now) { return now - tSlip < 5000 ? slip : Float.NaN; }

    static boolean flare(long now) { return now < flareUntil; }

    /** green under 20 % throttle with grip · amber 20 %+ or slip creeping up · red slip over 15 % or a spin flare. */
    static int state(float pct, float kmh, float slipPct, boolean flare) {
        if (flare || (!Float.isNaN(slipPct) && slipPct >= 15)) return RED;
        if ((!Float.isNaN(pct) && pct >= 20) || (!Float.isNaN(slipPct) && slipPct >= 6)) return AMBER;
        if ((Float.isNaN(kmh) || kmh < 1) && (Float.isNaN(pct) || pct < 5)) return IDLE;
        return GREEN;
    }
}
