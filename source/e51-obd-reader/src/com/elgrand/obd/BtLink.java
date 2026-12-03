package com.elgrand.obd;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;

import java.io.IOException;
import java.util.UUID;

/** Classic Bluetooth (SPP) link to an ELM327 dongle. Tries the three ways cheap dongles accept a connection. */
final class BtLink {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    static String how = "";

    private BtLink() { }

    static BluetoothAdapter adapter() {
        try { return BluetoothAdapter.getDefaultAdapter(); } catch (Throwable t) { return null; }
    }

    static String type(BluetoothDevice d) {
        try {
            switch (d.getType()) {
                case BluetoothDevice.DEVICE_TYPE_CLASSIC: return "classic Bluetooth";
                case BluetoothDevice.DEVICE_TYPE_LE: return "Bluetooth LE";
                case BluetoothDevice.DEVICE_TYPE_DUAL: return "classic + LE";
                default: return "type unknown";
            }
        } catch (Throwable t) { return "type unknown"; }
    }

    /** Bluetooth LE only (from what Android knows about it). */
    static boolean isLe(String mac) {
        try { BluetoothAdapter a = adapter(); return a != null && a.getRemoteDevice(mac).getType() == BluetoothDevice.DEVICE_TYPE_LE; } catch (Throwable t) { return false; }
    }

    static boolean isPhone(BluetoothDevice d) {
        try { BluetoothClass c = d.getBluetoothClass(); return c != null && c.getMajorDeviceClass() == BluetoothClass.Device.Major.PHONE; }
        catch (Throwable t) { return false; }
    }

    /** Connected right now (hidden Android call; null if this Android won't say). */
    static Boolean connected(BluetoothDevice d) {
        try { return (Boolean) BluetoothDevice.class.getMethod("isConnected").invoke(d); } catch (Throwable t) { return null; }
    }

    static String name(BluetoothDevice d) {
        try { String n = d.getName(); return n == null || n.isEmpty() ? d.getAddress() : n; } catch (Throwable t) { return d.getAddress(); }
    }

    /** Open the link: secure, then insecure, then RFCOMM channel 1 directly. */
    static BluetoothSocket open(String mac, ObdLog log) throws IOException {
        BluetoothAdapter a = adapter();
        if (a == null) throw new IOException("Android can't see a Bluetooth chip");
        if (!a.isEnabled()) throw new IOException("Bluetooth is off");
        try { a.cancelDiscovery(); } catch (Throwable ignored) { }
        BluetoothDevice d = a.getRemoteDevice(mac);
        IOException last = null;
        for (int k = 0; k < 3; k++) {
            BluetoothSocket s = null;
            String w = k == 0 ? "secure" : k == 1 ? "insecure" : "channel 1";
            long t0 = System.currentTimeMillis();
            try {
                if (k == 0) s = d.createRfcommSocketToServiceRecord(SPP);
                else if (k == 1) s = d.createInsecureRfcommSocketToServiceRecord(SPP);
                else s = (BluetoothSocket) d.getClass().getMethod("createRfcommSocket", int.class).invoke(d, 1);
                s.connect();
                how = w;
                log.add("Bluetooth linked to " + name(d) + " (" + mac + ", " + type(d) + ") · " + w + " · " + (System.currentTimeMillis() - t0) + " ms");
                return s;
            } catch (Throwable e) {
                log.add("Bluetooth " + w + " link failed after " + (System.currentTimeMillis() - t0) + " ms: " + e.getMessage());
                try { if (s != null) s.close(); } catch (Throwable ignored) { }
                last = e instanceof IOException ? (IOException) e : new IOException(String.valueOf(e));
            }
        }
        throw last;
    }
}
