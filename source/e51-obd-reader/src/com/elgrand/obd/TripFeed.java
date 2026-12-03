package com.elgrand.obd;

/** Latest engine readings for the trip recorder, set by the OBD session (plain Java; any thread). */
final class TripFeed {
    static volatile float kmh, maf, rpm;     // 121A speed km/h, 1209 air flow g/s, 1201 rpm
    static volatile long tKmh, tMaf, tRpm;   // System.currentTimeMillis() of each reading
    static volatile boolean connected;       // live OBD session running
    static volatile float speedFactor = 1f;  // car speed × this = true speed (learnt from GPS; the E51's mph converter box skews it)
    static volatile int speedSamples;        // steady-speed GPS comparisons behind speedFactor
    static volatile float gpsKmh = Float.NaN; // latest GPS speed (TripService)
    static volatile long tGps;

    static void feed(String id, float v, long t) {
        Snow.feed(id, v, t);
        if ("121A".equals(id)) { kmh = v * speedFactor; tKmh = t; }
        else if ("1209".equals(id)) { maf = v; tMaf = t; }
        else if ("1201".equals(id)) { rpm = v; tRpm = t; }
    }

    static boolean gpsFresh(long now) { return tGps > 0 && now - tGps < 3500 && !Float.isNaN(gpsKmh); }

    static boolean fresh(long t, long now) { return connected && t > 0 && now - t < 3000; }

    private TripFeed() { }
}
