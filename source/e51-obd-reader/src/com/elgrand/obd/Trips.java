package com.elgrand.obd;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Trip computer. Plain Java so it can be tested off the car; TripService calls tick() once a second on the
 * main thread with the GPS speed, and the OBD session adds engine figures through TripFeed while connected.
 *
 * Five totals: THIS trip (from moving off until the head unit sleeps or 10 min parked), TRIP 1 and TRIP 2
 * (until RESET), this WEEK (Monday to Sunday) and this MONTH. Distance, times and speeds come from the car's
 * speed when the dongle is connected, otherwise GPS. Fuel, mpg and rpm only while the dongle is connected;
 * engineDist says how much of the distance that covers.
 */
final class Trips {
    static final int THIS = 0, T1 = 1, T2 = 2, WEEK = 3, MONTH = 4, N = 5;
    static final String[] NAMES = {"THIS TRIP", "TRIP 1", "TRIP 2", "WEEK", "MONTH"};

    static final double AFR = 14.7, G_PER_L = 745, L_PER_GAL = 4.54609, MI_PER_M = 1 / 1609.344, MPH_PER_KMH = 0.621371;
    static final long GAP = 10 * 60_000L;          // head unit asleep this long → the trip has ended
    static final long PARKED = 10 * 60_000L;       // stood still this long with the engine off → the trip has ended
    static final float MOVE_KMH = 5, STILL_KMH = 2;

    interface Store { String get(String key); void put(String key, String value); }

    /** One set of totals. */
    static final class B {
        double dist, engineDist, fuel, idleFuel, rpmSum, rpmSec;   // metres, metres, litres, litres, rpm·s, s
        long drive, stop;                                          // ms
        int stops;
        float max = -1, min = -1, best = -1;                       // km/h, km/h (10 s average while moving), mpg (5 min)
        long start, end;                                           // wall clock ms (end 0 = still going)
        String key = "";                                           // WEEK / MONTH period key

        String save() {
            return dist + "," + engineDist + "," + fuel + "," + idleFuel + "," + rpmSum + "," + rpmSec + "," + drive + "," + stop + ","
                    + stops + "," + max + "," + min + "," + best + "," + start + "," + end + "," + key;
        }

        static B load(String s) {
            B b = new B();
            if (s == null) return b;
            try {
                String[] f = s.split(",", -1);
                b.dist = Double.parseDouble(f[0]); b.engineDist = Double.parseDouble(f[1]); b.fuel = Double.parseDouble(f[2]);
                b.idleFuel = Double.parseDouble(f[3]); b.rpmSum = Double.parseDouble(f[4]); b.rpmSec = Double.parseDouble(f[5]);
                b.drive = Long.parseLong(f[6]); b.stop = Long.parseLong(f[7]); b.stops = Integer.parseInt(f[8]);
                b.max = Float.parseFloat(f[9]); b.min = Float.parseFloat(f[10]); b.best = Float.parseFloat(f[11]);
                b.start = Long.parseLong(f[12]); b.end = Long.parseLong(f[13]); b.key = f[14];
            } catch (Exception e) { return new B(); }
            return b;
        }

        boolean empty() { return dist < 1 && drive == 0 && stop == 0; }
        float miles() { return (float) (dist * MI_PER_M); }
        float engineMiles() { return (float) (engineDist * MI_PER_M); }
        /** mpg over the part driven with the dongle connected, or -1 under 0.2 miles. */
        float mpg() {
            if (engineDist < 320 || fuel <= 0) return -1;
            return (float) ((engineDist * MI_PER_M) / (fuel / L_PER_GAL));
        }
        float avgKmh() { return drive < 10_000 ? -1 : (float) (dist / (drive / 1000.0) * 3.6); }
        float avgRpm() { return rpmSec < 10 ? -1 : (float) (rpmSum / rpmSec); }
    }

    final B[] b = new B[N];
    private final Store store;

    // ---- live state
    boolean tripOpen, moving, haveMoved;
    private long lastMono, lastSave, pendingStop, belowSince;
    private int fastTicks;
    float speedNow = -1;            // km/h, -1 unknown
    String source = "";             // "car", "GPS" or ""
    private final long[] wT = new long[16]; private final float[] wV = new float[16]; private int wN, wP; private long movingSince;
    private final long[] bT = new long[400]; private final double[] bD = new double[400], bF = new double[400];
    private final boolean[] bOk = new boolean[400]; private int bN, bP;

    // ---- event log (shown in the app log)
    private final List<String> events = new ArrayList<>();
    private final SimpleDateFormat evFmt = new SimpleDateFormat("dd MMM HH:mm:ss", Locale.UK);

    Trips(Store store, long wall) {
        this.store = store;
        for (int i = 0; i < N; i++) b[i] = B.load(store.get("trip" + i));
        String st = store.get("tripstate");
        long last = 0;
        if (st != null) { String[] f = st.split(","); try { tripOpen = f[0].equals("1"); last = Long.parseLong(f[1]); } catch (Exception ignored) { } }
        if (tripOpen && wall - last > GAP) { tripOpen = false; if (b[THIS].end == 0) b[THIS].end = last; event("Last trip closed (app was off since " + evFmt.format(new Date(last)) + ")"); }
        else if (tripOpen) event("Carrying on the trip from " + evFmt.format(new Date(b[THIS].start)));
        for (int i = 0; i < N; i++) if (b[i].start == 0) b[i].start = wall;
        String sf = store.get("speedfactor");
        if (sf != null) try { String[] f = sf.split(","); TripFeed.speedFactor = Float.parseFloat(f[0]); TripFeed.speedSamples = Integer.parseInt(f[1]); } catch (Exception ignored) { }
        roll(wall);
    }

    synchronized void event(String s) {
        events.add(evFmt.format(new Date()) + "  " + s);
        if (events.size() > 300) events.subList(0, 100).clear();
    }

    synchronized String eventLog() {
        StringBuilder sb = new StringBuilder();
        for (String e : events) sb.append(e).append('\n');
        return sb.toString();
    }

    // ------------------------------------------------------------------ the 1-second tick

    /**
     * @param wall    System.currentTimeMillis()
     * @param mono    SystemClock.elapsedRealtime() (keeps counting while the head unit sleeps)
     * @param gpsKmh  latest GPS speed, or NaN if no fresh GPS fix
     */
    void tick(long wall, long mono, float gpsKmh) {
        long dt = lastMono == 0 ? 0 : mono - lastMono;
        lastMono = mono;
        if (dt > GAP) {
            if (tripOpen) closeTrip(wall - dt, "head unit was asleep for " + dt / 60000 + " min");
            else event("Woke after " + dt / 60000 + " min");
            dt = 0;
        }
        if (dt < 0 || dt > 5000) dt = 0;          // a missed tick: don't guess
        roll(wall);

        learnSpeed(wall, gpsKmh);

        // speed: the car's own when the dongle is connected, else GPS
        float kmh = Float.NaN;
        if (TripFeed.fresh(TripFeed.tKmh, wall)) { kmh = TripFeed.kmh; source = "car"; }
        else if (!Float.isNaN(gpsKmh)) { kmh = gpsKmh; source = "GPS"; }
        else source = "";
        speedNow = Float.isNaN(kmh) ? -1 : kmh;
        boolean known = !Float.isNaN(kmh);
        boolean engineOn = TripFeed.fresh(TripFeed.tRpm, wall) && TripFeed.rpm > 300;

        if (known && kmh >= MOVE_KMH) fastTicks++; else fastTicks = 0;

        if (!tripOpen) {
            if (fastTicks >= 3 || engineOn) openTrip(wall, engineOn && fastTicks < 3 ? "engine running" : "moving");
            else { saveSoon(wall); return; }
        }
        double sec = dt / 1000.0;

        // moving / stopped, with a little hysteresis so GPS wobble at a standstill isn't driving
        boolean was = moving;
        if (known) {
            if (fastTicks >= 3) { moving = true; belowSince = 0; }
            else if (kmh < STILL_KMH) {
                if (belowSince == 0) belowSince = mono;
                if (moving && mono - belowSince >= 3000) moving = false;
            } else belowSince = 0;
        }
        if (moving && !was) {                       // pulled away
            if (haveMoved && pendingStop > 0) for (B x : b) { x.stop += pendingStop; x.stops++; }
            else if (pendingStop > 0) for (B x : b) x.stop += pendingStop;   // waiting before the first move: time, not a stop
            pendingStop = 0; haveMoved = true; movingSince = mono; wN = 0;
        }
        if (!moving && was) { pendingStop = 0; }   // just stopped

        double d = known && kmh >= 1.5 && (moving || fastTicks > 0) ? kmh / 3.6 * sec : 0;
        boolean engine = TripFeed.fresh(TripFeed.tMaf, wall);
        double fuel = engine ? TripFeed.maf / AFR / G_PER_L * sec : 0;
        boolean rpmOk = TripFeed.fresh(TripFeed.tRpm, wall) && TripFeed.rpm > 300;

        for (B x : b) {
            x.dist += d;
            if (moving) x.drive += dt;
            if (engine) { x.fuel += fuel; x.engineDist += d; if (!moving) x.idleFuel += fuel; }
            if (rpmOk) { x.rpmSum += TripFeed.rpm * sec; x.rpmSec += sec; }
            if (moving && known && kmh > x.max) x.max = kmh;
        }
        if (!moving) pendingStop += dt;

        // slowest 10-second average while moving
        if (moving && known && dt > 0 && kmh >= MOVE_KMH) {       // samples at walking pace and below don't count
            wT[wP] = mono; wV[wP] = kmh; wP = (wP + 1) % wT.length; if (wN < wT.length) wN++;
            if (mono - movingSince >= 10_000) {
                double s = 0; int n = 0;
                for (int k = 0; k < wN; k++) if (mono - wT[k] < 10_000) { s += wV[k]; n++; }
                if (n >= 7) { float avg = (float) (s / n); for (B x : b) if (x.min < 0 || avg < x.min) x.min = avg; }
            }
        }

        // best 5 minutes of mpg (needs the dongle connected for all five)
        if (dt > 0) {
            bT[bP] = mono; bD[bP] = d; bF[bP] = fuel; bOk[bP] = engine; bP = (bP + 1) % bT.length; if (bN < bT.length) bN++;
            double sd = 0, sf = 0; long oldest = mono; boolean ok = true;
            for (int k = 0; k < bN; k++) {
                if (mono - bT[k] > 300_000) continue;
                if (!bOk[k]) { ok = false; break; }
                sd += bD[k]; sf += bF[k]; if (bT[k] < oldest) oldest = bT[k];
            }
            if (ok && mono - oldest >= 295_000 && sd >= 1000 && sf > 0) {
                float m = (float) ((sd * MI_PER_M) / (sf / L_PER_GAL));
                if (m < 150) for (B x : b) if (m > x.best) x.best = m;
            }
        }

        // parked: the trip ends where the car stopped
        if (!moving && haveMoved && pendingStop >= PARKED && !engineOn) closeTrip(wall - pendingStop, "parked for 10 min");
        saveSoon(wall);
    }

    // ------------------------------------------------------------------ speed correction from GPS

    private final float[] ratios = new float[301];
    private int nRatio, pRatio;
    private float lastGps = Float.NaN;
    private long lastFactorSave;

    /** Steady driving above 20 mph with both speeds fresh: GPS ÷ car (raw) gives the correction; the median of the last 300 wins. */
    private void learnSpeed(long wall, float gps) {
        float prev = lastGps; lastGps = gps;
        if (Float.isNaN(gps) || !TripFeed.fresh(TripFeed.tKmh, wall)) return;
        float raw = TripFeed.kmh / TripFeed.speedFactor;
        if (gps < 32 || raw < 15 || Float.isNaN(prev) || Math.abs(gps - prev) > 1.5f) return;   // steady only
        float r = gps / raw;
        if (r < .5f || r > 2f) return;
        ratios[pRatio] = r; pRatio = (pRatio + 1) % 300; if (nRatio < 300) nRatio++;
        if (nRatio < 30) return;
        float[] s = java.util.Arrays.copyOf(ratios, nRatio);
        java.util.Arrays.sort(s);
        float f = Math.round(s[nRatio / 2] * 100) / 100f;
        int total = TripFeed.speedSamples + 1;
        TripFeed.speedSamples = total;
        if (Math.abs(f - TripFeed.speedFactor) >= .01f) {
            event("Speed correction ×" + Param.num(TripFeed.speedFactor, 2) + " → ×" + Param.num(f, 2) + " (GPS, " + nRatio + " steady samples)");
            TripFeed.speedFactor = f;
            store.put("speedfactor", f + "," + total); lastFactorSave = wall;
        } else if (wall - lastFactorSave > 60_000) { store.put("speedfactor", TripFeed.speedFactor + "," + total); lastFactorSave = wall; }
    }

    void resetSpeed() {
        TripFeed.speedFactor = 1f; TripFeed.speedSamples = 0; nRatio = 0; pRatio = 0;
        store.put("speedfactor", "1.0,0");
        event("Speed correction reset to ×1.00; learning again from GPS");
    }

    // ------------------------------------------------------------------ trips

    private void openTrip(long wall, String why) {
        B t = new B(); t.start = wall; b[THIS] = t;
        tripOpen = true; moving = false; haveMoved = false; pendingStop = 0; belowSince = 0; wN = 0; bN = 0;
        event("Trip started (" + why + ")");
        save(wall);
    }

    private void closeTrip(long endWall, String why) {
        if (!tripOpen) return;
        tripOpen = false; moving = false;
        b[THIS].end = endWall;
        pendingStop = 0;
        B t = b[THIS];
        event("Trip ended (" + why + "): " + fmt1(t.miles()) + " mi, " + hm(t.drive) + " driving"
                + (t.engineDist > 0 ? ", engine data " + fmt1(t.engineMiles()) + " mi, " + (t.mpg() > 0 ? fmt1(t.mpg()) + " mpg" : "mpg —") : ", no engine data"));
        save(endWall);
    }

    /** The head unit is going to sleep (screen off): save now. */
    void sleeping(long wall) { event("Screen off"); save(wall); }

    void reset(int i, long wall) {
        if (i != T1 && i != T2) return;
        B n = new B(); n.start = wall; b[i] = n;
        event(NAMES[i] + " reset");
        save(wall);
    }

    /** Stopped time to show, including the stop going on now. */
    long stopNow(int i) { return b[i].stop + (tripOpen && !moving ? pendingStop : 0); }
    int stopsNow(int i) { return b[i].stops + (tripOpen && !moving && haveMoved && pendingStop > 3000 ? 1 : 0); }

    // ------------------------------------------------------------------ week / month

    static String weekKey(long wall) {
        Calendar c = Calendar.getInstance(Locale.UK);
        c.setTimeInMillis(wall);
        int dow = c.get(Calendar.DAY_OF_WEEK);                   // Sunday = 1
        c.add(Calendar.DAY_OF_MONTH, -((dow + 5) % 7));          // back to Monday
        return new SimpleDateFormat("yyyyMMdd", Locale.UK).format(c.getTime());
    }

    static String monthKey(long wall) { return new SimpleDateFormat("yyyyMM", Locale.UK).format(new Date(wall)); }

    private void roll(long wall) {
        String wk = weekKey(wall), mk = monthKey(wall);
        if (!wk.equals(b[WEEK].key)) {
            if (!b[WEEK].key.isEmpty()) event("New week");
            B n = new B(); n.key = wk; n.start = periodStart(wk); b[WEEK] = n;
        }
        if (!mk.equals(b[MONTH].key)) {
            if (!b[MONTH].key.isEmpty()) event("New month");
            B n = new B(); n.key = mk; n.start = periodStart(mk + "01"); b[MONTH] = n;
        }
    }

    private static long periodStart(String yyyymmdd) {
        try { return new SimpleDateFormat("yyyyMMdd", Locale.UK).parse(yyyymmdd).getTime(); } catch (Exception e) { return System.currentTimeMillis(); }
    }

    // ------------------------------------------------------------------ saving

    private void saveSoon(long wall) { if (wall - lastSave > 15_000) save(wall); }

    synchronized void save(long wall) {
        lastSave = wall;
        for (int i = 0; i < N; i++) store.put("trip" + i, b[i].save());
        store.put("tripstate", (tripOpen ? "1" : "0") + "," + wall);
    }

    // ------------------------------------------------------------------ text

    static String fmt1(float v) { return Param.num(v, 1); }

    static String hm(long ms) {
        long m = ms / 60000;
        if (m >= 6000) return (m / 60) + " h";
        return (m / 60) + ":" + (m % 60 < 10 ? "0" : "") + (m % 60);
    }
}
