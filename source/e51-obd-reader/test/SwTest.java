package com.elgrand.obd;
import java.util.*;
public class SwTest {
    public static void main(String[] a) throws Exception {
        ObdLog log = new ObdLog();
        ObdSession s = new ObdSession(null, Arrays.asList("127.0.0.1"), Arrays.asList(35000), new ObdSession.Listener() {
            public void onStep(int st, int state, String t) { }
            public void onTable(Param[] t, String w) { }
            public void onProgress(String b) { }
            public void onUpdate() { }
            public void onEnded(String w) { System.out.println("ENDED " + w); }
            public void onJob(String t, int st) { }
        }, log);
        s.focus = Switches.ids(s.switchBytes);
        Thread t = new Thread(s); t.start();
        Thread.sleep(Integer.parseInt(a[0]));
        for (Switches.Sw w : s.switches) { int st = -1; for (Param p : s.switchBytes) if (p.id.equals(w.id)) st = Switches.state(w, p); System.out.println(String.format("%-18s %s", w.name, st < 0 ? "?" : st == 1 ? w.on : w.off)); }
        s.stop(); t.join(5000);
        String L = log.text(); int i = L.indexOf("Switches (last seen)"); if (i > 0) System.out.println(L.substring(i - 400, Math.min(L.length(), i + 300)));
    }
}
