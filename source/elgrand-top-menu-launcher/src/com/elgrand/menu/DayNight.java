package com.elgrand.menu;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import java.util.Calendar;
import java.util.TimeZone;

/** Day / night button lettering, like the E51: off-white by day, orange at night.
 *  The TV box can't see the headlight signal, so this goes by sunrise / sunset or set times. */
final class DayNight {
    static final int AUTO_SUN = 0, AUTO_TIMES = 1, ALWAYS_DAY = 2, ALWAYS_NIGHT = 3;
    static final String MODE = "dn_mode", DAY_AT = "dn_day", NIGHT_AT = "dn_night";   // minutes after midnight
    /** Location for sunrise / sunset and the weather: the town chosen on the Weather page (LOCATION),
     *  otherwise the middle of England, so across the UK sunset is out by well under an hour. */
    static final double DEF_LAT = 52.5, DEF_LON = -1.5;
    static boolean located(Context c) { return Prefs.s(c, "loc_lat", null) != null; }
    static double lat(Context c) { return num(Prefs.s(c, "loc_lat", null), DEF_LAT); }
    static double lon(Context c) { return num(Prefs.s(c, "loc_lon", null), DEF_LON); }
    private static double num(String s, double d) { try { return s == null ? d : Double.parseDouble(s); } catch (Exception e) { return d; } }

    private static long cachedAt; private static boolean cachedDay = false;

    static int mode(Context c) { return Prefs.i(c, MODE, AUTO_SUN); }

    /** True when buttons should use the daytime off-white lettering. Cached for 30 s. */
    static boolean isDay(Context c) {
        long now = System.currentTimeMillis();
        if (now - cachedAt < 30_000) return cachedDay;
        cachedAt = now;
        cachedDay = compute(c);
        return cachedDay;
    }
    static void reset() { cachedAt = 0; }

    private static boolean compute(Context c) {
        int m = mode(c);
        if (m == ALWAYS_DAY) return true;
        if (m == ALWAYS_NIGHT) return false;
        Calendar cal = Calendar.getInstance();
        int mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        int[] dn = m == AUTO_TIMES ? new int[]{Prefs.i(c, DAY_AT, 7 * 60), Prefs.i(c, NIGHT_AT, 19 * 60)} : sun(c, cal);
        return dn[0] < dn[1] ? mins >= dn[0] && mins < dn[1] : !(mins >= dn[1] && mins < dn[0]);
    }

    /** Today's sunrise and sunset in local minutes after midnight (NOAA sunrise equation). */
    static int[] sun(Context c, Calendar cal) {
        int n = cal.get(Calendar.DAY_OF_YEAR);
        double tz = TimeZone.getDefault().getOffset(cal.getTimeInMillis()) / 3600000.0;
        double la = lat(c), lo = lon(c);
        return new int[]{event(n, true, tz, la, lo), event(n, false, tz, la, lo)};
    }

    private static int event(int n, boolean rise, double tz, double LAT, double LON) {
        double zen = 90.833, lngHour = LON / 15;
        double t = n + ((rise ? 6 : 18) - lngHour) / 24;
        double M = 0.9856 * t - 3.289;
        double L = norm(M + 1.916 * sin(M) + 0.020 * sin(2 * M) + 282.634, 360);
        double RA = norm(Math.toDegrees(Math.atan(0.91764 * Math.tan(Math.toRadians(L)))), 360);
        RA = (RA + (Math.floor(L / 90) * 90 - Math.floor(RA / 90) * 90)) / 15;
        double sinDec = 0.39782 * sin(L), cosDec = Math.cos(Math.asin(sinDec));
        double cosH = (cos(zen) - sinDec * sin(LAT)) / (cosDec * cos(LAT));
        if (cosH > 1) return rise ? 12 * 60 : 12 * 60;          // sun never rises (polar winter)
        if (cosH < -1) return rise ? 0 : 24 * 60 - 1;          // never sets
        double H = (rise ? 360 - Math.toDegrees(Math.acos(cosH)) : Math.toDegrees(Math.acos(cosH))) / 15;
        double T = H + RA - 0.06571 * t - 6.622;
        double local = norm(T - lngHour, 24) + tz;
        return (int) Math.round(norm(local, 24) * 60);
    }
    private static double sin(double d) { return Math.sin(Math.toRadians(d)); }
    private static double cos(double d) { return Math.cos(Math.toRadians(d)); }
    private static double norm(double v, double m) { v %= m; return v < 0 ? v + m : v; }

    static String hhmm(int mins) { return String.format("%02d:%02d", (mins / 60) % 24, mins % 60); }

    /** Redraws every view on screen (used when day turns to night or back). */
    static void redrawAll(View v) {
        v.invalidate();
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) redrawAll(g.getChildAt(i)); }
    }
}
