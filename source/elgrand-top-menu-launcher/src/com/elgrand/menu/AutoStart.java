package com.elgrand.menu;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Opens the chosen apps one after another (after boot, after waking, or on test), then optionally returns home. */
final class AutoStart {
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Object TOKEN = new Object();
    private static long screenOffAt = 0;

    /** Called from the boot receiver and from the home screen's first start; runs once per boot. */
    static void onBoot(Context c) {
        if (!Prefs.b(c, Prefs.AUTO_BOOT, true)) return;
        long bootAt = System.currentTimeMillis() - SystemClock.elapsedRealtime();
        long last = Prefs.sp(c).getLong("auto_boot_at", 0);
        if (Math.abs(bootAt - last) < 120_000) return;        // already ran this boot
        if (SystemClock.elapsedRealtime() > 10 * 60_000) return; // launcher (re)started long after boot: not a boot
        Prefs.sp(c).edit().putLong("auto_boot_at", bootAt).apply();
        run(c, false);
    }

    static void screenOff() { screenOffAt = SystemClock.elapsedRealtime(); cancel(); }

    static void screenOn(Context c) {
        if (screenOffAt == 0 || !Prefs.b(c, Prefs.AUTO_WAKE, false)) return;
        long off = SystemClock.elapsedRealtime() - screenOffAt;
        screenOffAt = 0;
        if (off >= Prefs.i(c, Prefs.AUTO_WAKE_MIN, 10) * 60_000L) run(c, false);
    }

    static void cancel() { H.removeCallbacksAndMessages(TOKEN); }

    static void run(Context ctx, boolean test) {
        final Context c = ctx.getApplicationContext();
        cancel();
        List<Prefs.Auto> list = new ArrayList<>(Prefs.autos(c));
        int np = Prefs.i(c, Prefs.AUTO_NP, 0);
        if (list.isEmpty() && np == 0) {
            if (test) Toast.makeText(c, "No auto-start apps set", Toast.LENGTH_SHORT).show();
            return;
        }
        // stable sort by delay: same delay keeps list order
        Collections.sort(list, new Comparator<Prefs.Auto>() { public int compare(Prefs.Auto a, Prefs.Auto b) { return a.delay - b.delay; } });
        int i = 0, max = 0;
        for (final Prefs.Auto a : list) {
            long at = a.delay * 1000L + (i++) * 400L;   // small stagger for equal delays
            max = (int) Math.max(max, at);
            H.postAtTime(new Runnable() { public void run() { Apps.launch(c, a.cn); } }, TOKEN, SystemClock.uptimeMillis() + at);
        }
        if (np > 0) {
            // Now Playing wins over returning home; never before the last app has had a moment to open
            long at = Math.max(np * 1000L, list.isEmpty() ? 0 : max + 1500L);
            H.postAtTime(new Runnable() { public void run() {
                Intent n = new Intent(c, NowPlayingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                try { c.startActivity(n); } catch (Exception ignored) { }
            }}, TOKEN, SystemClock.uptimeMillis() + at);
        } else if (!list.isEmpty() && Prefs.b(c, Prefs.AUTO_HOME, true)) {
            long at = max + Prefs.i(c, Prefs.AUTO_HOME_DELAY, 3) * 1000L;
            H.postAtTime(new Runnable() { public void run() {
                Intent h = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                try { c.startActivity(h); } catch (Exception ignored) { }
            }}, TOKEN, SystemClock.uptimeMillis() + at);
        }
        if (test) Toast.makeText(c, "Auto-start running…", Toast.LENGTH_SHORT).show();
    }
}
