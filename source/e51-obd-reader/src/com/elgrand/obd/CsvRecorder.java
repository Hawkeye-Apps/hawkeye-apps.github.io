package com.elgrand.obd;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * RECORD: every live reading as one CSV row, written as it comes in to the app's own folder
 * (so nothing is lost if the app is closed), copied to Download on STOP / LOG.
 * Columns: time, seconds from start, id, name, value, unit, raw hex.
 */
final class CsvRecorder implements ObdSession.Recorder {
    final File file;
    private final BufferedWriter w;
    private final long t0 = System.currentTimeMillis();
    private final SimpleDateFormat ts = new SimpleDateFormat("HH:mm:ss.SSS", Locale.UK);
    private long lastFlush;
    volatile int rows;

    CsvRecorder(File dir, String name, String header) throws IOException {
        dir.mkdirs();
        file = new File(dir, name);
        w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), "UTF-8"), 32 * 1024);
        if (header != null && !header.isEmpty()) w.write("# " + header + "\n");
        w.write("time,seconds,id,name,value,unit,raw\n");
    }

    @Override public synchronized void value(Param p) {
        long now = System.currentTimeMillis();
        try {
            w.write(ts.format(new Date(now)));
            w.write(',');
            w.write(String.format(Locale.UK, "%.3f", (now - t0) / 1000.0));
            w.write(',');
            w.write(p.id); w.write(',');
            w.write(p.name.replace(",", " ")); w.write(',');
            w.write(p.text); w.write(',');
            w.write(p.unit); w.write(',');
            w.write(p.raw); w.write('\n');
            rows++;
            if (now - lastFlush > 2000) { w.flush(); lastFlush = now; }
        } catch (IOException ignored) { }
    }

    /** GPS speed next to each car-speed row, so the two can be compared (speed correction). */
    @Override public synchronized void gps(float kmh) {
        long now = System.currentTimeMillis();
        try {
            w.write(ts.format(new Date(now)) + "," + String.format(Locale.UK, "%.3f", (now - t0) / 1000.0) + ",GPS,GPS speed," + Param.num(kmh, 1) + ",km/h,\n");
            rows++;
        } catch (IOException ignored) { }
    }

    /** A marker row (MARK, A/C test, idle learn) so the analysis can find the moment. */
    synchronized void mark(String what) {
        long now = System.currentTimeMillis();
        try {
            w.write(ts.format(new Date(now)) + "," + String.format(Locale.UK, "%.3f", (now - t0) / 1000.0) + ",MARK," + what + ",,,\n");
            w.flush();
        } catch (IOException ignored) { }
    }

    synchronized void flush() { try { w.flush(); } catch (IOException ignored) { } }

    synchronized void close() { try { w.close(); } catch (IOException ignored) { } }
}
