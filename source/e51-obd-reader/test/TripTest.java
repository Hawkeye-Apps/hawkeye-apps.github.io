package com.elgrand.obd;
import java.util.*;
public class TripTest {
    static Map<String,String> m = new HashMap<>();
    static long wall = 1762761600000L, mono = 1000;   // Mon 10 Nov 2025 08:00 UTC-ish
    static Trips t;
    static void run(int secs, float gps, boolean obd, float maf, float rpm) {
        for (int i = 0; i < secs; i++) {
            wall += 1000; mono += 1000;
            if (obd) { TripFeed.connected = true; TripFeed.feed("121A", gps, wall); TripFeed.feed("1209", maf, wall); TripFeed.feed("1201", rpm, wall); }
            else TripFeed.connected = false;
            float g = Float.isNaN(gps) ? Float.NaN : gps + (gps < 1 ? (float) (Math.random() * 1.5) : 0);
            t.tick(wall, mono, g);
        }
    }
    static void show(String s) {
        Trips.B b = t.b[Trips.THIS];
        System.out.printf("%-28s open=%b mi=%.2f drive=%s stop=%s stops=%d max=%.0f min=%.0f mpg=%.1f eng=%.2fmi fuel=%.2fL idle=%.2fL rpm=%.0f best=%.1f | T1 mi=%.2f WEEK mi=%.2f%n",
            s, t.tripOpen, b.miles(), Trips.hm(b.drive), Trips.hm(t.stopNow(0)), t.stopsNow(0), b.max*0.621371, b.min*0.621371, b.mpg(), b.engineMiles(), b.fuel, b.idleFuel, b.avgRpm(), b.best, t.b[1].miles(), t.b[3].miles());
    }
    public static void main(String[] a) {
        Trips.Store st = new Trips.Store() { public String get(String k) { return m.get(k); } public void put(String k, String v) { m.put(k, v); } };
        t = new Trips(st, wall);
        run(120, 0f, false, 0, 0); show("parked, GPS wobble");
        run(10, 20f, false, 0, 0); run(300, 50f, false, 0, 0); show("5 min at 50 km/h (GPS)");
        run(60, 0f, false, 0, 0); show("stopped 1 min");
        run(360, 48.28f, true, 9f, 1800); show("6 min 30 mph with dongle");
        run(60, 0f, true, 2.5f, 750); show("idle 1 min with dongle");
        run(5, Float.NaN, false, 0, 0); run(120, 8f, false, 0, 0); show("crawl 2 min 5 mph");
        run(660, 0f, false, 0, 0); show("parked 11 min (engine off)");
        // sleep 40 min
        wall += 40 * 60000L; mono += 40 * 60000L;
        run(5, 0f, false, 0, 0); show("woke");
        run(60, 40f, false, 0, 0); show("new trip 1 min");
        // reload from store
        Trips t2 = new Trips(st, wall + 1000);
        System.out.println("reloaded open=" + t2.tripOpen + " mi=" + t2.b[0].miles() + " T1 mi=" + t2.b[1].miles());
        t.reset(Trips.T1, wall); System.out.println("T1 after reset " + t.b[1].miles());
        System.out.println("week key " + Trips.weekKey(wall) + " month " + Trips.monthKey(wall));
        System.out.print(t.eventLog());
    }
}
