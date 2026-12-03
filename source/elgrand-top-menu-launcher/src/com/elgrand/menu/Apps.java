package com.elgrand.menu;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import java.text.Collator;
import java.util.*;

final class Apps {
    static final class Entry {
        ComponentName cn; String label; Bitmap icon;
    }
    interface Done { void loaded(List<Entry> list); }

    private static volatile List<Entry> cache;
    private static final List<Done> waiting = new ArrayList<>();
    private static boolean loading;
    private static final Handler main = new Handler(Looper.getMainLooper());

    static List<Entry> cached() { return cache; }
    static void invalidate() { cache = null; }

    /** Loads the app list (with icons) on a background thread; callback on the main thread. */
    static void load(final Context ctx, Done cb) {
        final List<Entry> c = cache;
        if (c != null) { if (cb != null) cb.loaded(c); return; }
        synchronized (waiting) {
            if (cb != null) waiting.add(cb);
            if (loading) return;
            loading = true;
        }
        final Context app = ctx.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            final List<Entry> list = query(app);
            main.post(new Runnable() { public void run() {
                cache = list;
                List<Done> ws;
                synchronized (waiting) { ws = new ArrayList<>(waiting); waiting.clear(); loading = false; }
                for (Done d : ws) d.loaded(list);
            }});
        }}).start();
    }

    private static List<Entry> query(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, ResolveInfo> byPkg = new LinkedHashMap<>();
        // TV (leanback) entries first so TV apps open their TV interface.
        for (String cat : new String[]{"android.intent.category.LEANBACK_LAUNCHER", Intent.CATEGORY_LAUNCHER}) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            List<ResolveInfo> r;
            try { r = pm.queryIntentActivities(i, 0); } catch (Exception e) { continue; }
            for (ResolveInfo ri : r) {
                String p = ri.activityInfo.packageName;
                if (p.equals(c.getPackageName()) || byPkg.containsKey(p)) continue;
                byPkg.put(p, ri);
            }
        }
        int isz = (int) (128 * Math.max(1f, Style.u(c)));
        List<Entry> out = new ArrayList<>();
        for (ResolveInfo ri : byPkg.values()) {
            Entry e = new Entry();
            e.cn = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
            CharSequence l = ri.loadLabel(pm);
            e.label = l == null ? ri.activityInfo.packageName : l.toString().trim();
            try { e.icon = toBitmap(ri.loadIcon(pm), isz); } catch (Throwable t) { e.icon = null; }
            out.add(e);
        }
        final Collator col = Collator.getInstance();
        Collections.sort(out, new Comparator<Entry>() { public int compare(Entry a, Entry b) { return col.compare(a.label, b.label); } });
        return out;
    }

    static Bitmap toBitmap(Drawable d, int sz) {
        if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {
            Bitmap b = ((BitmapDrawable) d).getBitmap();
            return Bitmap.createScaledBitmap(b, sz, sz, true);
        }
        Bitmap b = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); d.setBounds(0, 0, sz, sz); d.draw(c);
        return b;
    }

    static Entry find(ComponentName cn) {
        List<Entry> c = cache;
        if (c == null || cn == null) return null;
        for (Entry e : c) if (e.cn.equals(cn)) return e;
        for (Entry e : c) if (e.cn.getPackageName().equals(cn.getPackageName())) return e;
        return null;
    }

    static String label(Context ctx, ComponentName cn) {
        Entry e = find(cn);
        if (e != null) return e.label;
        try { return ctx.getPackageManager().getApplicationLabel(ctx.getPackageManager().getApplicationInfo(cn.getPackageName(), 0)).toString(); }
        catch (Exception ex) { return null; }
    }

    /** Built-in apps that can't be removed (updated system apps still can't be fully uninstalled). */
    static boolean isSystem(Context c, String pkg) {
        try {
            int f = c.getPackageManager().getApplicationInfo(pkg, 0).flags;
            return (f & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (Exception e) { return false; }
    }
    static void uninstall(Context c, String pkg) {
        Intent i = new Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:" + pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i); } catch (Exception e) { info(c, pkg); }
    }
    static void info(Context c, String pkg) {
        Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i); } catch (Exception ignored) { }
    }

    /** Returns false if the app could not be started (e.g. uninstalled). */
    static boolean launch(Context c, ComponentName cn) {
        PackageManager pm = c.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).setComponent(cn);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try { c.startActivity(i); return true; } catch (Exception ignored) { }
        Intent l = null;
        try { l = pm.getLeanbackLaunchIntentForPackage(cn.getPackageName()); } catch (Throwable ignored) { }
        if (l == null) l = pm.getLaunchIntentForPackage(cn.getPackageName());
        if (l == null) return false;
        l.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(l); return true; } catch (Exception e) { return false; }
    }
}
