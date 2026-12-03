package com.elgrand.obd;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * On / off switches and relays, from NDS II Lite v1.56 (petrol V[] table): each is one bit
 * (1 << (bit - 1)) of the first data byte of a 22 13xx reply. Wording as NDS: On / Off, except
 * EVAP vent Close / Open, A/F sensors Lean / Rich, IAVL Cmplt / Yet, AWD / EPS NG / OK.
 */
final class Switches {
    static final class Sw {
        final String id, name, longName, on, off; final int bit;
        Sw(String id, int bit, String name, String longName, String on, String off) {
            this.id = id; this.bit = bit; this.name = name; this.longName = longName; this.on = on; this.off = off;
        }
    }

    private Switches() {}

    /** Petrol switches, most useful first. */
    static Sw[] petrol() {
        return new Sw[] {
                new Sw("1304", 8, "Ignition Sw", "Ignition Switch", "On", "Off"),
                new Sw("1302", 2, "Start Signal", "Start Signal", "On", "Off"),
                new Sw("1302", 3, "P/Neutral Sw", "Park/Neutral Switch", "On", "Off"),
                new Sw("130D", 5, "Brake Pedal Sw1", "Brake Pedal Switch 1", "On", "Off"),
                new Sw("130D", 6, "Brake Pedal Sw2", "Brake Pedal Switch 2", "On", "Off"),
                new Sw("1302", 1, "Cls Throttle", "Closed Throttle Position", "On", "Off"),
                new Sw("1302", 5, "A/C Signal Sw", "A/C Signal Switch", "On", "Off"),
                new Sw("1304", 2, "Air Con", "Air Con", "On", "Off"),
                new Sw("1307", 7, "A/C Relay", "A/C Relay", "On", "Off"),
                new Sw("1304", 5, "Heater Fan Sw", "Heater Fan Switch", "On", "Off"),
                new Sw("1302", 6, "Elect Load", "Electrical Load Signal", "On", "Off"),
                new Sw("1302", 4, "Power Steering", "Power Steering Switch", "On", "Off"),
                new Sw("130B", 6, "Radiator Fan", "Radiator Cooling Fan", "On", "Off"),
                new Sw("130B", 5, "Rad Fan High", "Radiator Cooling Fan High", "On", "Off"),
                new Sw("130A", 5, "Throttle Relay", "Throttle Relay Control", "On", "Off"),
                new Sw("1308", 4, "Fuel Pump", "Fuel Pump Relay", "On", "Off"),
                new Sw("1309", 2, "EVAP Vent", "EVAP Canister Vent Valve", "Close", "Open"),
                new Sw("1301", 1, "Snow Sw", "Snow Mode Switch", "On", "Off"),
                new Sw("1301", 5, "A/C Sig Sw 2", "A/C Signal Switch", "On", "Off"),
                new Sw("1306", 5, "VIAS S/V", "VIAS Solenoid Valve", "On", "Off"),
                new Sw("1306", 4, "Int Valve Sol B1", "Intake Valve Solenoid b1", "On", "Off"),
                new Sw("1306", 3, "Int Valve Sol B2", "Intake Valve Solenoid b2", "On", "Off"),
                new Sw("1303", 8, "Front O2 B1", "Sensor 1 Bank 1 A/F", "Lean", "Rich"),
                new Sw("1303", 7, "Front O2 B2", "Sensor 1 Bank 2 A/F", "Lean", "Rich"),
                new Sw("1303", 6, "Rear O2 B1", "Sensor 2 Bank 1 A/F", "Lean", "Rich"),
                new Sw("1303", 5, "Rear O2 B2", "Sensor 2 Bank 2 A/F", "Lean", "Rich"),
                new Sw("130B", 4, "O2 Heater F B1", "Sensor 1 Bank 1 Heater", "On", "Off"),
                new Sw("130B", 3, "O2 Heater F B2", "Sensor 1 Bank 2 Heater", "On", "Off"),
                new Sw("130B", 2, "O2 Heater R B1", "Sensor 2 Bank 1 Heater", "On", "Off"),
                new Sw("130B", 1, "O2 Heater R B2", "Sensor 2 Bank 2 Heater", "On", "Off"),
                new Sw("1305", 7, "Idle Learn", "Idle Air Volume Learn", "Cmplt", "Yet"),
                new Sw("1310", 1, "AWD/4WD", "AWD/4WD", "NG", "OK"),
                new Sw("1310", 2, "EPS", "EPS", "NG", "OK"),
        };
    }

    /** One 1-byte reading per status byte the switches use. */
    static Param[] bytes(Sw[] sw) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (Sw s : sw) ids.add(s.id);
        List<Param> l = new ArrayList<>();
        for (String id : ids) l.add(new Param(id, 1, "Switch byte " + id, "Sw " + id, 0, 1f, 0f, ""));
        return l.toArray(new Param[0]);
    }

    static String[] ids(Param[] bytes) {
        String[] r = new String[bytes.length];
        for (int i = 0; i < r.length; i++) r[i] = bytes[i].id;
        return r;
    }

    /** -1 unknown, 0 off, 1 on. */
    static int state(Sw s, Param b) {
        if (b == null || b.reads == 0 || b.state != Param.OK) return -1;
        return (((int) b.value) & (1 << (s.bit - 1))) != 0 ? 1 : 0;
    }
}
