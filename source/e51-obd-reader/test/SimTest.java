package com.elgrand.obd;
import java.util.*;
public class SimTest {
    static final Map<String, String> saved = new HashMap<>();
    static ObdSession run(int ms, boolean iavl, String[] focus) throws Exception {
        ObdLog log = new ObdLog();
        final Param[][] tab = new Param[1][];
        final int[] rec = new int[1];
        ObdSession s = new ObdSession(null, Arrays.asList("127.0.0.1"), Arrays.asList(35000), new ObdSession.Listener() {
            public void onStep(int st, int state, String t) { if (st == 3) System.out.println("STEP " + st + " " + state + " " + t); }
            public void onTable(Param[] t, String w) { tab[0] = t; }
            public void onProgress(String b) { if (b.contains("/s")) System.out.println("BAR " + b); }
            public void onUpdate() { }
            public void onEnded(String w) { System.out.println("ENDED " + w); }
            public void onJob(String t, int st) { System.out.println("JOB " + st + " " + t); }
        }, log);
        s.recorder = new ObdSession.Recorder() { public void value(Param p) { rec[0]++; } public void gps(float k) { } };
        s.store = new ObdSession.ProbeStore() {
            public String load(String e) { return saved.get(e); }
            public void save(String e, String d) { saved.put(e, d); }
        };
        s.focus = focus;
        Thread t = new Thread(s); t.start();
        if (iavl) { Thread.sleep(ms / 2); s.job = ObdSession.JOB_IAVL; Thread.sleep(ms / 2); } else Thread.sleep(ms);
        s.stop(); t.join(5000);
        System.out.println("CSV rows: " + rec[0] + "  econ mpgNow " + s.econ.mpgNow + " l/h " + s.econ.litresPerHour);
        String L = log.text();
        for (String line : L.split("\n")) if (line.matches(".*(REMEMBERED|Using the saved|Saved the reading|Screen asks|IAVL|IDLE AIR|3103|3203|3303|\\.\\.\\.|readings replied|Snapshot).*")) System.out.println("  | " + line);
        return s;
    }
    public static void main(String[] a) throws Exception {
        System.out.println("=== first start (full check)"); run(30000, false, null);
        System.out.println("=== second start (remembered), DASH focus, IAVL"); run(16000, true, new String[] {"1201", "121A", "1209", "1201", "1101", "1117", "1201", "1103"});
    }
}
