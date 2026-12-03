package com.elgrand.obd;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Session log kept in memory; written to a text file on LOG / STOP. */
final class ObdLog {
    private final StringBuilder sb = new StringBuilder(64 * 1024);
    private final SimpleDateFormat ts = new SimpleDateFormat("HH:mm:ss.SSS", Locale.UK);
    private static final int MAX = 900 * 1024;

    synchronized void add(String s) {
        if (sb.length() > MAX) {             // keep the start (set-up) and drop the middle of very long runs
            int cut = sb.indexOf("\n", MAX / 3);
            if (cut > 0) sb.delete(cut, Math.min(sb.length(), cut + MAX / 3)).insert(cut, "\n... (older lines dropped) ...\n");
        }
        sb.append(ts.format(new Date())).append("  ").append(s).append('\n');
    }

    synchronized void section(String title) {
        sb.append('\n').append("==== ").append(title).append(" ====").append('\n');
    }

    synchronized void raw(String s) { sb.append(s); }

    synchronized String text() { return sb.toString(); }

    synchronized void clear() { sb.setLength(0); }

    /** Show control characters so the log shows exactly what came back. */
    static String vis(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r') b.append("\\r");
            else if (c == '\n') b.append("\\n");
            else if (c < 32 || c > 126) b.append(String.format(Locale.UK, "\\x%02X", (int) c));
            else b.append(c);
        }
        return b.toString();
    }
}
