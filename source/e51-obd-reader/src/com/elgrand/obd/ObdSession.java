package com.elgrand.obd;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.net.SocketFactory;

/**
 * Talks to an ELM327-type dongle over TCP and to the Nissan engine ECU over the K-line,
 * using the same commands as NDS II Lite v1.56:
 *   atz, attafc, atsh8110fc (petrol ECU 0x10; diesel 8112fc), atwm013e, atsp5, atat2, ats0, atal, atfi,
 *   1a81 (ECU id), 3100 (supported work-support routines), then 22 + id (+ 0401) per reading (reply 62 + id + data).
 * Plain Java (no Android classes) so it can be tested on a desktop JVM.
 */
final class ObdSession implements Runnable {

    static final int STEP_WIFI = 0, STEP_DONGLE = 1, STEP_ECU = 2, STEP_ID = 3;
    static final int S_PENDING = 0, S_WORKING = 1, S_OK = 2, S_FAIL = 3;

    interface Listener {
        void onStep(int step, int state, String text);
        void onTable(Param[] table, String which);
        void onProgress(String barText);
        void onUpdate();
        void onEnded(String why);
        /** IDLE LEARN progress: state 0 working, 1 done OK, 2 failed. */
        void onJob(String text, int state);
    }

    /** Remembers which readings an ECU answers, so later starts skip the check. */
    interface ProbeStore {
        String load(String ecu);
        void save(String ecu, String data);
    }

    static final int JOB_NONE = 0, JOB_IAVL = 1;

    /** Gets every good reading (for the CSV). */
    interface Recorder { void value(Param p); void gps(float kmh); }

    // Readings refreshed most often (when the ECU answers them). RPM is read between every two of these.
    static final String RPM = "1201";
    static final List<String> FAST = Arrays.asList("121A", "1117", "1209", "110A", "120F", "1123", "1124", "1118", "1119", "1206", "120D");
    // Answer with formulas meant for other Nissan ECUs (first car test, ECU 23710-WL00C).
    static final Set<String> WRONG_FORMULA = new HashSet<>(Arrays.asList("1107", "1108", "1109", "1162", "110C", "110D"));
    // Sensors that can't really read raw 0: if they do at the check, the ECU hasn't got them.
    static final Set<String> ZERO_MEANS_MISSING = new HashSet<>(Arrays.asList(
            "1104", "1111", "111F", "1143", "1105", "1164", "1165", "1136", "1137", "113B", "122F", "1230",
            "112A", "1116", "1114", "1115", "1113", "1121", "1122", "1149", "1233", "112B", "1144", "1145", "111C"));
    static final String[] ROUTINES = new String[33];
    static { ROUTINES[3] = "Idle Air Volume Learn"; ROUTINES[6] = "Clear Self Learn"; }

    private final SocketFactory factory;
    private final List<String> hosts;
    private final List<Integer> ports;
    private final Listener out;
    final ObdLog log;
    volatile Recorder recorder;
    volatile ProbeStore store;
    volatile String[] focus;            // ids the screen wants, or null for everything
    volatile int job = JOB_NONE;
    final Economy econ = new Economy();

    private volatile boolean running = true;
    private Socket sock;
    private android.bluetooth.BluetoothSocket bt;
    private BleLink ble;
    volatile String linkHow = "";
    volatile String btMac;              // set: talk to a Bluetooth dongle instead of TCP
    volatile boolean checkOnly;         // BT CHECK: dongle + one ECU wake + ID, then stop
    volatile String fiReply = "", refused = "";
    volatile boolean ecuWoke, autoInit;
    private InputStream in;
    private OutputStream os;

    // Results for the log and the screen
    volatile String dongleId = "", dongleDesc = "", dongleVolts = "", stnId = "", protocol = "";
    volatile String ecuId = "", ecuPart = "", ecuIdRaw = "", engineType = "", address = "", routines = "", iavlStatus = "";
    volatile Param[] table = new Param[0];
    final Switches.Sw[] switches = Switches.petrol();
    final Param[] switchBytes = Switches.bytes(switches);
    volatile float rate;                 // readings per second in the live loop
    private String suffix = "0401";      // NDS adds "0401" after the identifier
    private String digit = "";           // ELM "expected responses" digit, if the speed test picks it
    private String lastTableType = "";
    private boolean lastTimedOut;
    private boolean speedDone;
    private volatile boolean inLive;

    ObdSession(SocketFactory factory, List<String> hosts, List<Integer> ports, Listener out, ObdLog log) {
        this.factory = factory; this.hosts = hosts; this.ports = ports;
        this.out = out; this.log = log;
    }

    void stop() {
        running = false;
        closeSocket();
    }

    // ------------------------------------------------------------------ main flow

    @Override public void run() {
        String why = "Stopped";
        try {
            if (!openSocket()) { why = "Dongle not reachable"; return; }
            if (!identifyDongle()) { why = "Dongle didn't answer"; return; }
            if (checkOnly) {
                ecuWoke = wakeEcu();
                if (ecuWoke) readEcuId();
                why = "Check done";
                return;
            }
            while (running) {
                if (!wakeEcu()) { if (running) sleep(4000); continue; }
                readEcuId();
                workSupport();
                if (table.length == 0 || !engineType.equals(lastTableType)) chooseTable();
                if (!loadProbe()) {
                    if (!speedDone) speedTest();
                    probe();
                    saveProbe();
                }
                inLive = true;
                TripFeed.connected = true;
                try { live(); } finally { inLive = false; TripFeed.connected = false; }   // returns when the ECU stops answering or on stop
                if (running) {
                    out.onStep(STEP_ECU, S_WORKING, "Lost · waking again…");
                    log.add("ECU stopped answering; trying fast init again");
                }
            }
        } catch (Exception e) {
            if (running) { why = "Error: " + e; log.add("Session error: " + e); }
        } finally {
            closeSocket();
            log.section("RESULTS");
            summary();
            running = false;
            out.onEnded(why);
        }
    }

    // ------------------------------------------------------------------ socket

    private boolean openSocket() {
        out.onStep(STEP_DONGLE, S_WORKING, "Connecting…");
        if (btMac != null) {
            for (int n = 1; running && n <= 3; n++) {
                if (n > 1) out.onStep(STEP_DONGLE, S_WORKING, "Bluetooth · try " + n);
                try {
                    // Classic (SPP) first, even when Android calls the dongle "LE": cheap ELM327s (MAC 00:1D:A5…) are classic
                    // but some head units record them as LE. Then real LE (GATT) if classic fails.
                    try {
                        bt = BtLink.open(btMac, log);
                        in = new java.io.BufferedInputStream(bt.getInputStream(), 512); os = bt.getOutputStream(); linkHow = "classic Bluetooth · " + BtLink.how;
                    } catch (IOException classic) {
                        bt = null;
                        if (!BtLink.isLe(btMac) || !running) throw classic;
                        ble = BleLink.open(btMac, log);
                        in = ble.in; os = ble.out; linkHow = "Bluetooth LE · " + ble.how;
                    }
                    address = "Bluetooth " + btMac;
                    return true;
                } catch (IOException e) {
                    if (n == 3 || !running) { out.onStep(STEP_DONGLE, S_FAIL, "No Bluetooth link · " + e.getMessage()); return false; }
                    try { Thread.sleep(1500); } catch (InterruptedException ie) { return false; }
                }
            }
            return false;
        }
        // Straight after the Wi-Fi switch the PX5 often has no address on the dongle network yet, so the first
        // try fails at once ("unreachable") and only a second START worked. Keep trying the
        // dongle's own address for up to 15 s before sweeping the other addresses.
        String h0 = hosts.isEmpty() ? null : hosts.get(0);
        int p0 = ports.isEmpty() ? 35000 : ports.get(0);
        if (h0 != null && !h0.isEmpty()) {
            long until = System.currentTimeMillis() + 15_000;
            for (int n = 1; running && System.currentTimeMillis() < until; n++) {
                if (n > 1) out.onStep(STEP_DONGLE, S_WORKING, "Waiting for the dongle's network · try " + n);
                if (tryOpen(h0, p0, 2500)) return true;
                try { Thread.sleep(1000); } catch (InterruptedException e) { return false; }
            }
        }
        LinkedHashSet<String> tried = new LinkedHashSet<>();
        if (h0 != null) tried.add(h0 + ":" + p0);
        for (int p : ports) {
            for (String h : hosts) {
                if (!running) return false;
                if (h == null || h.isEmpty()) continue;
                String key = h + ":" + p;
                if (!tried.add(key)) continue;
                out.onStep(STEP_DONGLE, S_WORKING, "Trying " + key);
                if (tryOpen(h, p, 5000)) return true;
            }
        }
        out.onStep(STEP_DONGLE, S_FAIL, "Not reachable · check address");
        return false;
    }

    private boolean tryOpen(String h, int p, int timeoutMs) {
        String key = h + ":" + p;
        long t0 = System.currentTimeMillis();
        Socket s = null;
        try {
            s = factory != null ? factory.createSocket() : new Socket();
            s.connect(new InetSocketAddress(h, p), timeoutMs);
            s.setTcpNoDelay(true);
            s.setSoTimeout(250);                   // reads return as soon as bytes arrive; this only paces the wait loop
            sock = s; in = new java.io.BufferedInputStream(s.getInputStream(), 512); os = s.getOutputStream();
            address = key;
            log.add("TCP connected to " + key + " in " + (System.currentTimeMillis() - t0) + " ms");
            return true;
        } catch (IOException e) {
            log.add("TCP " + key + " failed after " + (System.currentTimeMillis() - t0) + " ms: " + e.getMessage());
            try { if (s != null) s.close(); } catch (IOException ignored) { }
            return false;
        }
    }

    private void closeSocket() {
        try { if (sock != null) sock.close(); } catch (IOException ignored) { }
        try { if (bt != null) bt.close(); } catch (IOException ignored) { }
        if (ble != null) ble.close();
    }

    // ------------------------------------------------------------------ ELM text exchange

    /**
     * Send a command + CR and read until the '>' prompt or the timeout. If the prompt doesn't come in time,
     * keep reading (up to 2.5 s more) so a late reply is counted for this command and can't be taken as the
     * answer to the next one (first car test: 113E's reply arrived as 114A's).
     */
    String send(String cmd, int timeoutMs, boolean logIt) throws IOException {
        if (!running) throw new IOException("stopped");
        try { while (in.available() > 0) in.read(); } catch (IOException ignored) { }
        long t0 = System.currentTimeMillis();
        os.write((cmd + "\r").getBytes("US-ASCII"));
        os.flush();
        StringBuilder b = new StringBuilder();
        boolean prompt = readUntilPrompt(b, t0 + timeoutMs);
        boolean late = false;
        if (!prompt && running) {
            late = true;
            prompt = readUntilPrompt(b, System.currentTimeMillis() + 2500);
        }
        lastTimedOut = late;
        String r = b.toString();
        if (logIt || late) log.add("> " + cmd + "   < " + ObdLog.vis(r) + (late ? (prompt ? "  [late]" : "  [no prompt]") : "") + "  (" + (System.currentTimeMillis() - t0) + " ms)");
        return r;
    }

    private boolean readUntilPrompt(StringBuilder b, long deadline) throws IOException {
        while (running && System.currentTimeMillis() < deadline) {
            int c;
            if ((bt != null || ble != null) && in.available() == 0) {        // Bluetooth reads block with no timeout: poll instead
                try { Thread.sleep(4); } catch (InterruptedException e) { throw new IOException("stopped"); }
                continue;
            }
            try { c = in.read(); } catch (SocketTimeoutException e) { continue; }
            if (c < 0) throw new IOException("Dongle closed the connection");
            if (c == '>') return true;
            if (c != 0) b.append((char) c);
        }
        return false;
    }

    /** Upper case, no spaces / CR / LF, echo removed. */
    static String clean(String cmd, String r) {
        String s = r.replace("\r", "").replace("\n", "").replace(" ", "").toUpperCase(Locale.UK);
        String c = cmd.toUpperCase(Locale.UK).replace(" ", "");
        if (s.startsWith(c)) s = s.substring(c.length());
        return s;
    }

    static String firstLine(String r) {
        for (String l : r.split("[\r\n]+")) { String t = l.trim(); if (!t.isEmpty() && !t.equalsIgnoreCase("OK")) return t; }
        return "";
    }

    private static boolean ok(String r) { return r.toUpperCase(Locale.UK).contains("OK"); }

    private static String stripEcho(String cmd, String r) {
        String t = r.trim();
        if (t.toUpperCase(Locale.UK).startsWith(cmd)) t = t.substring(cmd.length());
        return t;
    }

    private static String ascii(String hex) {
        StringBuilder a = new StringBuilder();
        for (int k = 0; k + 1 < hex.length(); k += 2) {
            int v = Integer.parseInt(hex.substring(k, k + 2), 16);
            if (v >= 32 && v < 127) a.append((char) v);
        }
        return a.toString();
    }

    // ------------------------------------------------------------------ dongle

    private boolean identifyDongle() throws IOException {
        log.section("DONGLE");
        out.onStep(STEP_DONGLE, S_WORKING, "Resetting…");
        String z = send("ATZ", 4000, true);
        if (clean("ATZ", z).isEmpty()) {            // some clones need a second try
            z = send("ATZ", 4000, true);
            if (clean("ATZ", z).isEmpty()) { out.onStep(STEP_DONGLE, S_FAIL, "No reply to ATZ"); return false; }
        }
        send("ATE0", 1500, true);
        dongleId = firstLine(stripEcho("ATI", send("ATI", 1500, true)));
        dongleDesc = firstLine(stripEcho("AT@1", send("AT@1", 1500, true)));
        dongleVolts = firstLine(stripEcho("ATRV", send("ATRV", 1500, true)));
        String sti = firstLine(stripEcho("STI", send("STI", 1500, true)));
        stnId = sti.contains("?") ? "" : sti;      // OBDLink / STN chips answer STI; plain ELM clones say "?"
        if (!stnId.isEmpty()) send("STDI", 1500, true);
        log.add("Dongle: " + dongleId + " | @1: " + dongleDesc + " | volts: " + dongleVolts + " | STN: " + (stnId.isEmpty() ? "none (ELM327 type)" : stnId));
        String shown = dongleId.isEmpty() ? "Replied (no ID)" : dongleId;
        if (!dongleVolts.isEmpty() && !dongleVolts.contains("?")) shown += " · " + dongleVolts;
        out.onStep(STEP_DONGLE, S_OK, shown);
        return true;
    }

    // ------------------------------------------------------------------ ECU

    private boolean wakeEcu() throws IOException {
        log.section("ECU WAKE (K-line, ISO 14230 fast init)");
        out.onStep(STEP_ECU, S_WORKING, "Waking ECU…");
        out.onProgress("Waking the engine ECU…");
        for (String hdr : new String[] {"8110FC"}) {     // petrol engine ECU (E51 VQ35)
            if (!running) return false;
            String[] setup = {"ATTAFC", "ATSH" + hdr, "ATWM013E", "ATSP5", "ATAT2", "ATS0", "ATAL"};
            for (String c : setup) {
                String r = send(c, 2000, true);
                if (!ok(r)) log.add("  (no OK for " + c + "; carrying on)");
                if (r.contains("?") && !refused.contains(c)) refused += (refused.isEmpty() ? "" : ", ") + c;
            }
            String fi = send("ATFI", 8000, true);
            fiReply = firstLine(stripEcho("ATFI", fi));
            if (ok(fi) && !fi.toUpperCase(Locale.UK).contains("ERROR")) {
                engineType = "petrol";
                protocol = firstLine(stripEcho("ATDP", send("ATDP", 1500, true)));
                log.add("Fast init OK with header " + hdr + " (" + engineType + " ECU), protocol: " + protocol);
                out.onStep(STEP_ECU, S_OK, "K-line fast init OK · " + engineType);
                if (speedDone && !digit.isEmpty()) log.add("Using request form 22+id" + suffix + "+" + digit + " from the speed test");
                return true;
            }
            log.add("Fast init failed with header " + hdr + ": " + ObdLog.vis(fi));
            if (fi.contains("?") && running) {
                // Copy chips often lack the ATFI command but still start the bus by themselves on the first request
                // (ELM "automatic init" for protocol 5). Ask for the ECU ID and see if the bus comes up.
                log.add("Dongle has no ATFI command: trying its automatic start-up with 1A81");
                String r = send("1A81", 8000, true);
                String u = r.toUpperCase(Locale.UK);
                if (u.replace(" ", "").contains("5A") && !u.contains("ERROR") && !u.contains("UNABLE") && !u.contains("NO DATA")) {
                    autoInit = true;
                    engineType = "petrol";
                    protocol = firstLine(stripEcho("ATDP", send("ATDP", 1500, true)));
                    log.add("Automatic start-up OK with header " + hdr + ", protocol: " + protocol);
                    out.onStep(STEP_ECU, S_OK, "K-line auto start-up OK · " + engineType);
                    return true;
                }
                log.add("Automatic start-up failed: " + ObdLog.vis(r));
            }
        }
        out.onStep(STEP_ECU, S_FAIL, "No answer · ignition on?");
        out.onProgress("ECU not answering · ignition on? Retrying…");
        return false;
    }

    /**
     * 1A81. The E51 ECU answers 5A 31 57 4C 30 30 43 ("1WL00C"), without the 81 echo.
     * NDS skips the byte after 5A and shows the next five characters: WL00C → part number 23710-WL00C.
     */
    private void readEcuId() throws IOException {
        log.section("ECU ID");
        out.onStep(STEP_ID, S_WORKING, "Reading…");
        String r = send("1A81", 2500, true);
        String c = clean("1A81", r);
        int i = c.indexOf("5A");
        if (i < 0) { out.onStep(STEP_ID, S_FAIL, "No reply"); ecuIdRaw = c; log.add("No 5A reply to 1A81"); return; }
        String hex = c.substring(i + 2).replaceAll("[^0-9A-F]", "");
        if (hex.length() % 2 == 1) hex = hex.substring(0, hex.length() - 1);
        ecuIdRaw = hex;
        ecuId = ascii(hex).trim();
        String after = hex.length() >= 2 ? ascii(hex.substring(2)) : "";
        ecuPart = after.length() >= 5 ? after.substring(0, 5) : after;
        log.add("ECU id raw: 5A " + hex + "  text: \"" + ecuId + "\"  part number (as NDS): 23710-" + ecuPart);
        out.onStep(STEP_ID, ecuPart.isEmpty() ? S_FAIL : S_OK, ecuPart.isEmpty() ? "Raw " + hex : "23710-" + ecuPart);
    }

    /** Read-only: which work-support routines the ECU offers (3100), and IAVL status (22 1305). */
    private void workSupport() throws IOException {
        log.section("WORK SUPPORT (read only)");
        String r = send("3100", 2000, true);
        String c = clean("3100", r);
        int i = c.indexOf("71");
        if (i >= 0 && c.length() >= i + 12) {
            StringBuilder list = new StringBuilder();
            for (int k = 0; k < 4; k++) {
                int mask = Integer.parseInt(c.substring(i + 4 + k * 2, i + 6 + k * 2), 16);
                for (int bit = 0; bit < 8; bit++) {
                    if ((mask & (0x80 >> bit)) != 0) {
                        int n = k * 8 + bit + 1;
                        if (list.length() > 0) list.append(", ");
                        list.append(n).append(ROUTINES[n] != null ? " " + ROUTINES[n] : "");
                    }
                }
            }
            routines = list.toString();
            log.add("Supported routines (bitmask " + c.substring(i + 4, i + 12) + "): " + (routines.isEmpty() ? "none" : routines));
        } else {
            log.add("No 71 reply to 3100: " + ObdLog.vis(r));
        }
        String s = send("221305" + suffix, 1500, true);
        String sc = clean("221305" + suffix, s);
        int j = sc.indexOf("621305");
        if (j >= 0 && sc.length() >= j + 8) {
            int v = Integer.parseInt(sc.substring(j + 6, j + 8), 16);
            iavlStatus = (v & 0x40) != 0 ? "complete" : "not yet";
            log.add("Status byte 1305 = " + sc.substring(j + 6, j + 8) + " → IAVL " + iavlStatus + " (bit 0x40, as NDS)");
        }
    }

    private void chooseTable() {
        table = Params.petrol();
        lastTableType = engineType;
        out.onTable(table, "petrol");
    }

    // ------------------------------------------------------------------ speed test

    /**
     * The clone took ~285 ms per reading in the first car test, probably waiting out its reply timeout.
     * Try the request forms (with / without NDS's 0401, with / without the ELM "1 response expected" digit),
     * then shorter ATST timeouts, and keep the fastest that answers every time.
     */
    private void speedTest() throws IOException {
        log.section("SPEED TEST");
        out.onProgress("Testing the fastest way to ask…");
        Param p = find(RPM);
        if (p == null) p = table[0];
        String[][] forms = {{"0401", ""}, {"0401", "1"}, {"", ""}, {"", "1"}};
        float best = Float.MAX_VALUE; String[] bestForm = forms[0];
        for (String[] f : forms) {
            float ms = timeForm(p, f[0], f[1], 5);
            log.add(String.format(Locale.UK, "  22 %s%s%s : %s", p.id, f[0], f[1].isEmpty() ? "" : " +" + f[1], ms < 0 ? "not reliable" : String.format(Locale.UK, "%.0f ms", ms)));
            if (ms >= 0 && ms < best - 10) { best = ms; bestForm = f; }   // prefer the NDS form unless clearly faster
        }
        suffix = bestForm[0]; digit = bestForm[1];
        if (best > 150 && digit.isEmpty()) {
            String[] st = {"19", "10", "0A"};      // 100, 64, 40 ms (ATST × 4 ms)
            String kept = "";
            for (String v : st) {
                send("ATST" + v, 1500, true);
                float ms = timeForm(p, suffix, digit, 5);
                log.add(String.format(Locale.UK, "  ATST%s : %s", v, ms < 0 ? "not reliable" : String.format(Locale.UK, "%.0f ms", ms)));
                if (ms < 0) break;
                if (ms < best - 10) { best = ms; kept = v; }
            }
            send(kept.isEmpty() ? "ATST32" : "ATST" + kept, 1500, true);
            if (!kept.isEmpty()) log.add("Keeping ATST" + kept);
        }
        if (best == Float.MAX_VALUE) { suffix = "0401"; digit = ""; log.add("Speed test inconclusive; keeping the NDS form"); }
        else log.add(String.format(Locale.UK, "Using 22 + id%s%s : about %.0f ms a reading", suffix.isEmpty() ? "" : " + " + suffix, digit.isEmpty() ? "" : " + digit " + digit, best));
        speedDone = true;
    }

    private float timeForm(Param p, String sfx, String dg, int n) throws IOException {
        String cmd = "22" + p.id + sfx + dg;
        long total = 0;
        for (int k = 0; k < n; k++) {
            long t0 = System.currentTimeMillis();
            String r = send(cmd, 1500, false);
            long dt = System.currentTimeMillis() - t0;
            String c = clean(cmd, r);
            if (lastTimedOut || !c.contains("62" + p.id) || c.contains("?")) return -1;
            total += dt;
        }
        return total / (float) n;
    }

    private Param find(String id) {
        for (Param p : table) if (p.id.equals(id)) return p;
        return null;
    }

    // ------------------------------------------------------------------ readings

    /** Ask for one reading. Retries once after a late reply. */
    int query(Param p, boolean logIt) throws IOException {
        String cmd = "22" + p.id + suffix + digit;
        String r = send(cmd, 1500, logIt);
        if (lastTimedOut) {
            String r2 = send(cmd, 1500, true);
            if (clean(cmd, r2).contains("62" + p.id)) r = r2;
        }
        String c = clean(cmd, r);
        String key = "62" + p.id;
        int i = c.indexOf(key);
        if (i >= 0 && p.decode(c.substring(i + key.length()))) {
            if (p.id.equals("121A")) econ.speed(p.value * TripFeed.speedFactor);
            else if (p.id.equals("1209")) econ.maf(p.value, p.when);
            TripFeed.feed(p.id, p.value, p.when);
            Recorder rec = recorder;
            if (rec != null && inLive) {
                rec.value(p);
                if (p.id.equals("121A") && TripFeed.gpsFresh(System.currentTimeMillis())) rec.gps(TripFeed.gpsKmh);
            }
            return Param.OK;
        }
        if (c.contains("7F22")) { p.state = Param.REFUSED; return Param.REFUSED; }
        if (c.contains("?")) {
            if (!digit.isEmpty()) { log.add("Dongle rejected the response digit; dropping it"); digit = ""; return query(p, logIt); }
            if (!suffix.isEmpty()) { log.add("Dongle rejected the 0401 suffix; using plain 22 + id from now on"); suffix = ""; return query(p, logIt); }
        }
        if (p.state != Param.OK) p.state = Param.NO_REPLY;
        return Param.NO_REPLY;
    }

    private void probe() throws IOException {
        log.section("CHECKING EVERY " + engineType.toUpperCase(Locale.UK) + " READING");
        int n = table.length, okCount = 0;
        for (Param p : table) p.reset();
        out.onUpdate();
        for (int i = 0; i < n && running; i++) {
            Param p = table[i];
            out.onProgress("Checking " + (i + 1) + " / " + n + " · " + okCount + " replying");
            int s = query(p, true);
            if (s == Param.OK) {
                okCount++;
                if (WRONG_FORMULA.contains(p.id)) { p.state = Param.NOT_USED; p.why = "formula for other ECUs"; }
                else if (ZERO_MEANS_MISSING.contains(p.id) && p.raw.matches("0+")) { p.state = Param.NOT_USED; p.why = "always 0 · sensor not fitted?"; }
            }
            log.add("  " + p.id + " " + p.name + ": " + stateName(p.state) + (s == Param.OK ? " = " + p.text + " " + p.unit + " (raw " + p.raw + ")" + (p.why.isEmpty() ? "" : " · " + p.why) : ""));
            out.onUpdate();
        }
        log.add(okCount + " of " + n + " readings replied");
    }

    private Param byId(String id) {
        for (Param p : table) if (p.id.equals(id) && p.state == Param.OK) return p;
        for (Param p : switchBytes) if (p.id.equals(id) && p.state != Param.REFUSED) return p;
        return null;
    }

    private static final String[] TRIP_IDS = {"121A", "1209", "1201", "1301"};      // 1301: the Snow switch, so SNOW can pop up on any page
    private static final long[] TRIP_AGE = {900, 900, 2500, 1000};

    private void live() throws IOException {
        Param rpm = null;
        List<Param> fast = new ArrayList<>(), slow = new ArrayList<>(), all = new ArrayList<>();
        for (Param p : table) {
            if (p.state != Param.OK) continue;
            all.add(p);
            if (p.id.equals(RPM)) rpm = p;
            else if (FAST.contains(p.id)) fast.add(p);
            else slow.add(p);
        }
        int used = all.size();
        log.section("LIVE (" + used + " readings: RPM" + (rpm != null ? "" : " missing") + ", " + fast.size() + " fast, " + slow.size() + " slow)");
        if (used == 0) {
            out.onProgress("No readings replied · see log");
            while (running) { sleep(3000); send("3E", 1500, false); }   // keep the session alive
            return;
        }
        // Default round (ALL DATA / CONNECTION pages): RPM before every second fast reading, then three slow readings.
        List<Param> defRound = new ArrayList<>();
        for (int k = 0; k < fast.size(); k++) {
            if (rpm != null && k % 2 == 0) defRound.add(rpm);
            defRound.add(fast.get(k));
        }
        if (rpm != null && defRound.isEmpty()) defRound.add(rpm);
        int fails = 0, si = 0, bi = 0, count = 0;
        long lastSnap = 0, tRate = System.currentTimeMillis();
        String[] lastFocus = null;
        while (running) {
            if (job == JOB_IAVL) { job = JOB_NONE; iavl(); }
            String[] f = focus;
            if (f != lastFocus) { lastFocus = f; log.add("Screen asks for: " + (f == null ? "everything" : Arrays.toString(f))); }
            List<Param> todo = new ArrayList<>();
            if (f == null) {
                todo.addAll(defRound);
                for (int k = 0; k < 3 && !slow.isEmpty(); k++) todo.add(slow.get(si++ % slow.size()));
            } else {
                for (String id : f) { Param p = byId(id); if (p != null) todo.add(p); }
                todo.add(all.get(bi++ % all.size()));          // one background reading per round keeps the rest fresh
            }
            // the trip recorder needs speed and air flow about once a second (and rpm now and then) on every page
            long tn = System.currentTimeMillis();
            for (int k = 0; k < TRIP_IDS.length; k++) {
                Param p = byId(TRIP_IDS[k]);
                if (p != null && !todo.contains(p) && tn - p.when > TRIP_AGE[k]) todo.add(p);
            }
            for (Param p : todo) {
                if (!running || job != JOB_NONE) break;
                if (query(p, false) == Param.OK) fails = 0;
                else if (++fails > 20) { log.add("20 failed replies in a row"); return; }
                count++;
                out.onUpdate();
            }
            long now = System.currentTimeMillis();
            if (now - tRate > 2000) {
                rate = count * 1000f / (now - tRate);
                count = 0; tRate = now;
                out.onProgress("Live · " + String.format(Locale.UK, "%.1f", rate) + "/s" + (recorder != null ? " · REC" : ""));
            }
            if (now - lastSnap > 30000) { lastSnap = now; snapshot(); }
        }
    }

    // ------------------------------------------------------------------ remembered check

    private boolean loadProbe() {
        ProbeStore st = store;
        if (st == null || ecuPart.isEmpty()) return false;
        String d = st.load(ecuPart + "/" + engineType);
        if (d == null || !d.startsWith("v1|")) return false;
        String[] parts = d.split("\\|", -1);
        if (parts.length < 4) return false;
        suffix = parts[1]; digit = parts[2]; speedDone = true;
        for (Param p : table) p.reset();
        int ok = 0;
        for (String e : parts[3].split(",")) {
            int c = e.indexOf(':');
            if (c < 0) continue;
            Param p = find(e.substring(0, c));
            if (p == null) continue;
            p.state = Integer.parseInt(e.substring(c + 1));
            if (p.state == Param.NOT_USED) p.why = WRONG_FORMULA.contains(p.id) ? "formula for other ECUs" : "always 0 · sensor not fitted?";
            if (p.state == Param.OK) ok++;
        }
        log.section("REMEMBERED CHECK");
        log.add("Using the saved reading check for ECU 23710-" + ecuPart + ": " + ok + " readings live, request form 22+id" + suffix + (digit.isEmpty() ? "" : " +digit " + digit) + " (Settings › RE-CHECK READINGS to redo)");
        out.onUpdate();
        return ok > 0;
    }

    private void saveProbe() {
        ProbeStore st = store;
        if (st == null || ecuPart.isEmpty() || !running) return;
        StringBuilder b = new StringBuilder("v1|").append(suffix).append('|').append(digit).append('|');
        for (Param p : table) {
            int s = p.state == Param.OK || p.state == Param.NOT_USED || p.state == Param.REFUSED ? p.state : Param.NO_REPLY;
            b.append(p.id).append(':').append(s).append(',');
        }
        st.save(ecuPart + "/" + engineType, b.toString());
        log.add("Saved the reading check for next time");
    }

    // ------------------------------------------------------------------ IDLE LEARN (IAVL)

    /**
     * Idle Air Volume Learn, as NDS II Lite v1.56 does it: 3103FFFF (start routine 03) → 71;
     * 3203 → 72 (or 7F..78 = ECU busy: keep listening for the 72); 3303 → 73 03.. = complete.
     * Conditions are checked on screen before this is queued.
     */
    private void iavl() throws IOException {
        log.section("IDLE AIR VOLUME LEARN");
        out.onJob("Starting idle learn…", 0);
        String r = send("3103FFFF", 3000, true);
        if (!clean("3103FFFF", r).contains("71")) { out.onJob("ECU refused to start the learn (" + firstLine(r) + ")", 2); return; }
        out.onJob("Learning · keep the engine idling, don't touch anything", 0);
        r = send("3203", 3000, true);
        String c = clean("3203", r);
        long t0 = System.currentTimeMillis();
        while (running && !c.contains("72") && c.contains("7F") && System.currentTimeMillis() - t0 < 60000) {
            // response pending: the ECU is still learning; wait for its final answer
            StringBuilder more = new StringBuilder();
            readUntilPrompt(more, System.currentTimeMillis() + 3000);
            if (more.length() > 0) { log.add("  ... " + ObdLog.vis(more.toString())); c += clean("", more.toString()); }
            out.onJob("Learning · " + (System.currentTimeMillis() - t0) / 1000 + " s", 0);
            if (!c.contains("72") && more.length() == 0) { r = send("3303", 3000, true); if (clean("3303", r).contains("73")) { c += "72"; break; } }
        }
        if (!c.contains("72")) { out.onJob("Idle learn didn't finish (" + c + ") · restart the engine and check the service manual", 2); return; }
        r = send("3303", 5000, true);
        if (clean("3303", r).contains("730")) {
            String s = send("221305" + suffix + digit, 1500, true);
            String sc = clean("221305", s);
            int j = sc.indexOf("621305");
            if (j >= 0 && sc.length() >= j + 8) iavlStatus = (Integer.parseInt(sc.substring(j + 6, j + 8), 16) & 0x40) != 0 ? "complete" : "not yet";
            log.add("IAVL finished; status now " + iavlStatus);
            out.onJob("Idle learn complete", 1);
        } else {
            out.onJob("Idle learn failed (" + firstLine(r) + ") · restart the engine and check the service manual", 2);
        }
    }

    private void snapshot() {
        StringBuilder b = new StringBuilder(String.format(Locale.UK, "Snapshot (%.1f readings/s):", rate));
        for (Param p : table) if (p.state == Param.OK && p.reads > 0) b.append("  ").append(p.shortName).append('=').append(p.text).append(p.unit);
        log.add(b.toString());
    }

    private void summary() {
        log.add("Address: " + address + " | Dongle: " + dongleId + " | @1: " + dongleDesc + " | STN: " + stnId + " | volts: " + dongleVolts);
        log.add("ECU: " + engineType + " | protocol: " + protocol + " | id: \"" + ecuId + "\" (raw 5A " + ecuIdRaw + ") | part 23710-" + ecuPart
                + " | request form: 22+id" + (suffix.isEmpty() ? "" : "+" + suffix) + (digit.isEmpty() ? "" : " +digit " + digit));
        log.add("Work support: " + (routines.isEmpty() ? "unknown" : routines) + " | IAVL status: " + (iavlStatus.isEmpty() ? "unknown" : iavlStatus));
        int ok = 0;
        StringBuilder b = new StringBuilder();
        for (Param p : table) {
            b.append(String.format(Locale.UK, "  %s %-34s %-9s", p.id, p.name, stateName(p.state)));
            if (p.reads > 0) {
                if (p.state == Param.OK) ok++;
                b.append(String.format(Locale.UK, " last %s %s  min %s  max %s  reads %d  raw %s%s",
                        p.text, p.unit, p.fmt(p.min), p.fmt(p.max), p.reads, p.raw, p.why.isEmpty() ? "" : "  (" + p.why + ")"));
            }
            b.append('\n');
        }
        log.raw(b.toString());
        log.add(ok + " of " + table.length + " readings live");
        StringBuilder sw = new StringBuilder();
        for (Param p : switchBytes) if (p.reads > 0 || p.state == Param.REFUSED)
            sw.append(String.format(Locale.UK, "  switch byte %s: %s%s\n", p.id, p.state == Param.REFUSED ? "refused" : "raw " + p.raw, p.reads > 0 ? " (" + p.reads + " reads)" : ""));
        for (Switches.Sw w : switches) {
            int st = Switches.state(w, null);
            for (Param p : switchBytes) if (p.id.equals(w.id)) st = Switches.state(w, p);
            if (st >= 0) sw.append(String.format(Locale.UK, "  %-18s %s\n", w.name, st == 1 ? w.on : w.off));
        }
        if (sw.length() > 0) { log.add("Switches (last seen):"); log.raw(sw.toString()); }
    }

    static String stateName(int s) {
        switch (s) {
            case Param.OK: return "OK";
            case Param.NO_REPLY: return "no reply";
            case Param.REFUSED: return "refused";
            case Param.NOT_USED: return "not used";
            default: return "untested";
        }
    }

    private void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) { } }
}
