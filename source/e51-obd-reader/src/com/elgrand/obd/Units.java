package com.elgrand.obd;

/**
 * Display units. Everything inside the app is kept in km/h, metres and UK mpg (the ECU reports km/h: it's a
 * Japanese-market E51), and converted here for the screen. Settings › UNITS: MPH (default) or KM/H.
 * In KM/H mode economy is shown as km/L, as on the car's own 燃費 display.
 */
final class Units {
    static volatile boolean metric;

    static final float MPH_PER_KMH = 0.621371f, KML_PER_MPG = 0.354006f;   // 1 UK mpg = 1.609344 km / 4.54609 L

    static float speed(float kmh) { return metric ? kmh : kmh * MPH_PER_KMH; }
    static String speedUnit() { return metric ? "km/h" : "mph"; }

    static float dist(double metres) { return (float) (metric ? metres / 1000.0 : metres / 1609.344); }
    static String distUnit() { return metric ? "km" : "mi"; }

    static float econ(float ukMpg) { return ukMpg < 0 ? ukMpg : metric ? ukMpg * KML_PER_MPG : ukMpg; }
    static String econUnit() { return metric ? "km/L" : "mpg"; }
    static float econMax() { return metric ? 16 : 40; }
    static float[] econScale() { return metric ? new float[] {0, 4, 8, 12, 16} : new float[] {0, 10, 20, 30, 40}; }

    private Units() { }
}
