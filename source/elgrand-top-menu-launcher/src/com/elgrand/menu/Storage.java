package com.elgrand.menu;

import android.content.Context;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.io.File;
import java.util.Locale;

/** Free space for the Apps bar: internal storage, and the first USB stick / SD card that is mounted. */
final class Storage {
    private Storage() {}

    static String[] read(Context c) {
        String in = "INT  " + gb(free(Environment.getDataDirectory())) + " free";
        String ext = "No USB / SD";
        for (File f : removable(c)) {
            long b = free(f); if (b <= 0) continue;
            ext = kind(c, f) + "  " + gb(b) + " free";
            break;
        }
        return new String[]{in, ext};
    }

    /** Mounted SD cards / USB sticks, found several ways because TV-box firmwares differ:
     *  Android's own list of volumes, this app's per-volume folders (…/Android/data/<pkg>/files),
     *  /storage/XXXX-XXXX, and the older Amlogic mount points. Only folders that can be listed are kept. */
    private static java.util.List<File> cache; private static long cacheAt;
    static java.util.List<File> removable(Context c) {   // cached for 10 s: the Apps bar asks on every page turn
        long now = android.os.SystemClock.elapsedRealtime();
        if (cache == null || now - cacheAt > 10000) { cache = find(c); cacheAt = now; }
        return cache;
    }
    private static java.util.List<File> find(Context c) {
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        java.util.List<File> out = new java.util.ArrayList<>();
        String internal = Environment.getExternalStorageDirectory().getAbsolutePath();
        java.util.List<File> cand = new java.util.ArrayList<>();
        try {   // 1. Android's volume list (path via reflection on older releases)
            StorageManager sm = (StorageManager) c.getSystemService(Context.STORAGE_SERVICE);
            for (StorageVolume v : sm.getStorageVolumes()) {
                if (!v.isRemovable()) continue;
                File d = null;
                if (android.os.Build.VERSION.SDK_INT >= 30) d = v.getDirectory();
                else try { d = (File) StorageVolume.class.getMethod("getPathFile").invoke(v); } catch (Throwable ignored) { }
                if (d != null) cand.add(d);
            }
        } catch (Throwable ignored) { }
        try {   // 2. per-volume app folders: strip /Android/data/... to get the card's root
            for (File f : c.getExternalFilesDirs(null)) {
                if (f == null) continue;
                String p = f.getAbsolutePath(); int k = p.indexOf("/Android/data/");
                if (k > 0) cand.add(new File(p.substring(0, k)));
            }
        } catch (Throwable ignored) { }
        File[] st = new File("/storage").listFiles();   // 3. /storage/XXXX-XXXX
        if (st != null) for (File f : st) cand.add(f);
        for (String p : new String[]{"/storage/sdcard1", "/storage/extSdCard", "/storage/external_storage/sdcard1",
                "/mnt/external_sd", "/mnt/extsd", "/mnt/sdcard/external_sd", "/mnt/usb_storage", "/mnt/media_rw"}) cand.add(new File(p));
        for (File f : cand) {
            String p = f.getAbsolutePath();
            if (p.equals(internal) || p.startsWith("/storage/emulated") || p.equals("/storage/self") || p.equals("/storage")) continue;
            if (p.equals("/mnt/media_rw") || p.equals("/mnt/usb_storage")) {   // folders of volumes
                File[] sub = f.listFiles(); if (sub != null) for (File x : sub) add(x, seen, out);
                continue;
            }
            add(f, seen, out);
        }
        return out;
    }
    private static void add(File f, java.util.Set<String> seen, java.util.List<File> out) {
        try {
            String key = f.getCanonicalPath();
            if (!f.isDirectory() || f.listFiles() == null || !seen.add(key)) return;
            out.add(f);
        } catch (Throwable ignored) { }
    }

    /** "SD CARD" or "USB" for a removable volume. */
    static String name(Context c, File f) { return kind(c, f).equals("SD") ? "SD CARD" : "USB"; }

    private static long free(File f) {
        try { return new StatFs(f.getPath()).getAvailableBytes(); } catch (Throwable t) { return -1; }
    }

    static String kind(Context c, File f) {
        try {
            StorageVolume v = ((StorageManager) c.getSystemService(Context.STORAGE_SERVICE)).getStorageVolume(f);
            String d = v != null ? v.getDescription(c) : null;
            if (d != null && d.toUpperCase(Locale.ROOT).contains("SD")) return "SD";
        } catch (Throwable ignored) {}
        return "USB";
    }

    private static String gb(long b) {
        if (b < 0) return "?";
        double g = b / 1e9;
        return String.format(Locale.UK, g >= 100 ? "%.0f GB" : "%.1f GB", g);
    }
}
