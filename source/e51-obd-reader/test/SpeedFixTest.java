package com.elgrand.obd;
import java.util.*;
public class SpeedFixTest {
    public static void main(String[] a) {
        Map<String,String> m = new HashMap<>();
        Trips.Store st = new Trips.Store() { public String get(String k) { return m.get(k); } public void put(String k, String v) { m.put(k, v); } };
        long wall = 1762761600000L, mono = 1000;
        Trips t = new Trips(st, wall);
        TripFeed.connected = true;
        for (int i = 0; i < 120; i++) {           // speedo 65 mph = 104.6 km/h true; ECU says 78.9
            wall += 1000; mono += 1000;
            TripFeed.feed("121A", 78.9f, wall); TripFeed.feed("1209", 30f, wall); TripFeed.feed("1201", 2400f, wall);
            t.tick(wall, mono, 104.6f + (float) (Math.random() - .5));
        }
        System.out.println("factor " + TripFeed.speedFactor + " samples " + TripFeed.speedSamples + " stored " + m.get("speedfactor"));
        System.out.println("shown mph " + Math.round(78.9f * TripFeed.speedFactor * 0.621371f) + "; trip miles over 2 min " + t.b[0].miles());
    }
}
