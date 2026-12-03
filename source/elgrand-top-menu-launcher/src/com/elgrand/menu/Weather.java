package com.elgrand.menu;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Weather for the home bar (date and weather), the Weather page and the screensaver.
 *  Forecast: Open-Meteo (free, no account) - one request every 30 min gives now, the next 7 hours and 6 days.
 *  Warnings: the Met Office regional RSS feed for the chosen town's region (UK only; none elsewhere).
 *  Location: the town chosen with LOCATION on the Weather page, otherwise the middle of England.
 *  The last good forecast is kept, so the page opens instantly. */
final class Weather {
    interface Listener { void changed(); }
    static Listener home, page, saver;          // the home bar, the Weather page and the screensaver (when showing)
    private static long fetchedAt;
    private static boolean busy;
    private static int gen;   // bumped when the town changes, so an older request can't overwrite the new forecast
    private static Data data;
    private static final Handler H = new Handler(Looper.getMainLooper());
    static final int HOURS = 7, DAYS = 6;

    /** One parsed forecast. Strings are built once here, not while drawing. */
    static final class Data {
        String temp = "--°", feels = "", cond = "", icon = "cloud", place = "", updated = "", trend = "", trendIcon = "trend_flat", warning = "";
        final String[] hTemp = new String[HOURS], hTime = new String[HOURS], hIcon = new String[HOURS];
        final String[] dName = new String[DAYS], dJp = new String[DAYS], dIcon = new String[DAYS], dHi = new String[DAYS], dLo = new String[DAYS];
        int hours, days;
    }

    static Data data(Context c) {
        if (data == null) {
            String js = Prefs.s(c, "wx_json", null);
            if (js != null) try { data = parse(js, Prefs.s(c, "wx_warn", ""), Prefs.s(c, "wx_place", ""), Prefs.s(c, "wx_time", "")); } catch (Throwable ignored) { }
        }
        return data;
    }


    static void refresh(Context ctx, boolean force) {
        final Context c = ctx.getApplicationContext();
        notifyListeners(c);
        if (busy || (!force && System.currentTimeMillis() - fetchedAt < 30 * 60_000L)) return;
        busy = true;
        final int g = gen;
        final double la = DayNight.lat(c), lo = DayNight.lon(c);
        final String region = Prefs.s(c, "wx_region", "");
        new Thread(new Runnable() { public void run() {
            String js = null, warn = null, place = null;
            try {
                js = get(String.format(Locale.ROOT, "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f"
                        + "&current=temperature_2m,apparent_temperature,weather_code,is_day"
                        + "&hourly=temperature_2m,weather_code,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min"
                        + "&timezone=auto&forecast_days=7", la, lo), 65536);
            } catch (Throwable ignored) { }
            if (js != null) {
                if (region.length() > 0) try { warn = warning(get("https://www.metoffice.gov.uk/public/data/PWSCache/WarningsRSS/Region/" + region, 65536)); } catch (Throwable ignored) { }
                place = Prefs.s(c, "wx_place", "");
            }
            final String fjs = js, fwarn = warn == null ? "" : warn, fplace = place;   // no stale warnings if the feed fails
            H.post(new Runnable() { public void run() {
                busy = false;
                if (g != gen) { refresh(c, true); return; }
                if (fjs != null) {
                    try {
                        String t = new SimpleDateFormat("HH:mm", Locale.UK).format(new Date());
                        Data d = parse(fjs, fwarn, fplace, t);
                        data = d; fetchedAt = System.currentTimeMillis();
                        Prefs.sp(c).edit().putString("wx_json", fjs).putString("wx_warn", fwarn).putString("wx_place", fplace)
                                .putString("wx_time", t).apply();
                    } catch (Throwable e) { fetchedAt = System.currentTimeMillis() - 25 * 60_000L; }
                } else fetchedAt = System.currentTimeMillis() - 25 * 60_000L;   // failed: try again in ~5 min
                notifyListeners(c);
            }});
        }}).start();
    }

    private static void notifyListeners(Context c) {
        data(c);
        if (home != null) home.changed();
        if (page != null) page.changed();
        if (saver != null) saver.changed();
    }

    static String get(String url, int max) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(8000); h.setReadTimeout(8000);
        try (InputStream in = h.getInputStream()) {
            byte[] buf = new byte[8192]; int n, len = 0;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            while ((n = in.read(buf)) > 0 && (len += n) < max) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } finally { h.disconnect(); }
    }

    /** Met Office warning regions and rough centres; the nearest one is picked for a UK town. */
    private static final String[] REG = {"os","he","gr","st","ta","dg","ni","wl","nw","ne","yh","wm","em","ee","sw","se"};
    private static final double[] REG_LAT = {60.2,57.5,57.2,55.8,56.4,55.3,54.6,52.3,54.0,54.9,53.8,52.5,52.9,52.3,50.8,51.3};
    private static final double[] REG_LON = {-1.4,-5.0,-2.6,-4.8,-3.6,-3.3,-6.7,-3.7,-2.7,-1.7,-1.0,-2.2,-0.9,0.5,-3.8,-0.5};
    static String region(double lat, double lon) {
        int best = 0; double bd = 1e9, k = Math.cos(Math.toRadians(lat));
        for (int i = 0; i < REG.length; i++) {
            double dy = lat - REG_LAT[i], dx = (lon - REG_LON[i]) * k, d = dx * dx + dy * dy;
            if (d < bd) { bd = d; best = i; }
        }
        return REG[best];
    }

    /** One town from the search. */
    static final class Place { String name, label, cc; double lat, lon; }

    /** Town search (Open-Meteo geocoding, free, no account). Call off the main thread. */
    static java.util.List<Place> search(String q) throws Exception {
        String js = get("https://geocoding-api.open-meteo.com/v1/search?count=8&language=en&format=json&name="
                + java.net.URLEncoder.encode(q, "UTF-8"), 65536);
        java.util.List<Place> out = new java.util.ArrayList<>();
        JSONArray a = new JSONObject(js).optJSONArray("results");
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Place p = new Place();
            p.name = o.optString("name"); p.cc = o.optString("country_code");
            p.lat = o.optDouble("latitude"); p.lon = o.optDouble("longitude");
            String a1 = o.optString("admin2", o.optString("admin1", ""));
            p.label = p.name + (a1.length() > 0 && !a1.equals(p.name) ? ", " + a1 : "") + ", " + o.optString("country", p.cc);
            out.add(p);
        }
        // towns in the box's own country first (the list is otherwise ordered by population worldwide)
        final String home = Locale.getDefault().getCountry();
        java.util.Collections.sort(out, new java.util.Comparator<Place>() { public int compare(Place a, Place b) {
            return Boolean.compare(!home.equalsIgnoreCase(a.cc), !home.equalsIgnoreCase(b.cc)); } });
        return out;
    }

    /** Saves the chosen town for the weather and sunrise / sunset (null = back to the default). */
    static void setPlace(Context c, Place p) {
        android.content.SharedPreferences.Editor e = Prefs.sp(c).edit();
        if (p == null) e.remove("loc_lat").remove("loc_lon").putString("wx_place", "").putString("wx_region", "");
        else e.putString("loc_lat", String.valueOf(p.lat)).putString("loc_lon", String.valueOf(p.lon)).putString("wx_place", p.name)
                .putString("wx_region", "GB".equalsIgnoreCase(p.cc) ? region(p.lat, p.lon) : "");
        e.remove("wx_json").remove("wx_warn").apply();
        data = null; fetchedAt = 0; gen++;
        DayNight.reset();
        refresh(c, true);
    }

    /** First warning title in the Met Office RSS, shortened: "Yellow warning of fog affecting East of England" -> "Yellow fog warning · East of England". */
    static String warning(String rss) {
        int i = rss.indexOf("<item>");
        if (i < 0) return "";
        int a = rss.indexOf("<title>", i), b = rss.indexOf("</title>", a);
        if (a < 0 || b < 0) return "";
        String t = rss.substring(a + 7, b).replace("<![CDATA[", "").replace("]]>", "").replace("&amp;", "&").trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^(\\w+) warning of (.+?) affecting (.+)$").matcher(t);
        return m.find() ? cap(m.group(1)) + " " + m.group(2).toLowerCase(Locale.UK) + " warning · " + m.group(3) : t;
    }

    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.UK); }

    private static final String[] DAY_EN = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"}, DAY_JP = {"日", "月", "火", "水", "木", "金", "土"};

    static Data parse(String js, String warn, String place, String time) throws Exception {
        JSONObject o = new JSONObject(js), cur = o.getJSONObject("current");
        Data d = new Data();
        boolean day = cur.optInt("is_day", 1) == 1;
        int code = cur.getInt("weather_code");
        d.temp = Math.round(cur.getDouble("temperature_2m")) + "°";
        d.feels = "Feels like " + Math.round(cur.getDouble("apparent_temperature")) + "°";
        d.cond = text(code); d.icon = icon(code, day);
        d.warning = warn == null ? "" : warn; d.place = place == null ? "" : place; d.updated = time == null ? "" : time;
        // next hours: from the current hour on ("Now" first)
        JSONObject h = o.getJSONObject("hourly");
        JSONArray ht = h.getJSONArray("time"), hv = h.getJSONArray("temperature_2m"), hc = h.getJSONArray("weather_code"), hd = h.getJSONArray("is_day");
        String now = cur.getString("time").substring(0, 13);   // "2026-10-30T08"
        int start = 0;
        for (int i = 0; i < ht.length(); i++) if (ht.getString(i).substring(0, 13).compareTo(now) >= 0) { start = i; break; }
        String rainAt = null;
        for (int i = 0; i < HOURS && start + i < ht.length(); i++) {
            int k = start + i, hcode = hc.getInt(k);
            d.hTemp[i] = Math.round(hv.getDouble(k)) + "°";
            d.hTime[i] = i == 0 ? "Now" : ht.getString(k).substring(11, 16);
            d.hIcon[i] = icon(hcode, hd.getInt(k) == 1);
            if (rainAt == null && i > 0 && wet(hcode) && !wet(code)) rainAt = d.hTime[i];
            d.hours = i + 1;
        }
        JSONObject dl = o.getJSONObject("daily");
        JSONArray dt = dl.getJSONArray("time"), dc = dl.getJSONArray("weather_code"), dx = dl.getJSONArray("temperature_2m_max"), dn = dl.getJSONArray("temperature_2m_min");
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        java.util.Calendar cal = java.util.Calendar.getInstance();
        for (int i = 0; i < DAYS && i < dt.length(); i++) {
            cal.setTime(iso.parse(dt.getString(i)));
            int w = cal.get(java.util.Calendar.DAY_OF_WEEK) - 1;
            d.dName[i] = DAY_EN[w]; d.dJp[i] = DAY_JP[w];
            d.dIcon[i] = icon(dc.getInt(i), true);
            d.dHi[i] = Math.round(dx.getDouble(i)) + "°"; d.dLo[i] = " / " + Math.round(dn.getDouble(i)) + "°";
            d.days = i + 1;
        }
        // one-line outlook when there is no warning
        if (rainAt != null) { d.trend = "Rain likely from " + rainAt; d.trendIcon = "rain"; }
        else if (d.days >= 3) {   // the icon matches the message: down / up / flat arrow
            double t0 = dx.getDouble(0), t2 = (dx.getDouble(1) + dx.getDouble(2)) / 2;
            if (t2 - t0 <= -3) { d.trend = "Cooling over the next 2 days"; d.trendIcon = "trend"; }
            else if (t2 - t0 >= 3) { d.trend = "Warming over the next 2 days"; d.trendIcon = "trend_up"; }
            else { d.trend = "Little change over the next 2 days"; d.trendIcon = "trend_flat"; }
        }
        return d;
    }

    private static boolean wet(int c) { return c >= 51 && c <= 67 || c >= 80 && c <= 82 || c >= 95; }

    /** WMO weather code -> our pixel icon (wx_*.png). */
    static String icon(int c, boolean day) {
        if (c == 0) return day ? "sun" : "moon";
        if (c == 1 || c == 2) return day ? "partly" : "moon";
        if (c == 3) return "cloud";
        if (c == 45 || c == 48) return "fog";
        if (c >= 51 && c <= 67) return "rain";
        if (c >= 71 && c <= 77 || c == 85 || c == 86) return "snow";
        if (c >= 80 && c <= 82) return day ? "showers" : "rain";
        if (c >= 95) return "thunder";
        return "cloud";
    }

    static String text(int c) {
        if (c == 0) return "CLEAR";
        if (c == 1) return "MAINLY CLEAR";
        if (c == 2) return "PARTLY CLOUDY";
        if (c == 3) return "CLOUDY";
        if (c == 45 || c == 48) return "FOG";
        if (c >= 51 && c <= 57) return "DRIZZLE";
        if (c >= 61 && c <= 67) return "RAIN";
        if (c >= 71 && c <= 77) return "SNOW";
        if (c >= 80 && c <= 82) return "SHOWERS";
        if (c == 85 || c == 86) return "SNOW SHOWERS";
        if (c >= 95) return "THUNDERSTORMS";
        return "";
    }
}
