package com.elgrand.obd;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/**
 * Bluetooth LE ("Bluetooth 4.0") ELM327 dongle: finds the dongle's serial-style service (FFF0, FFE0, 18F0, Vgate …),
 * subscribes to its notify characteristic and writes commands to its write characteristic. Looks like a stream to ObdSession.
 */
final class BleLink extends BluetoothGattCallback implements Closeable {
    static Context ctx;                              // set by MainActivity (connectGatt needs one)
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private final Object lock = new Object();
    private final byte[] ring = new byte[8192];
    private int head, tail;
    private volatile int state;                      // 0 connecting, 1 connected, 2 services found, -1 dropped
    private volatile boolean opDone, closed;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic tx, rx;
    String how = "";

    final InputStream in = new InputStream() {
        @Override public int read() throws IOException {
            synchronized (lock) {
                long end = System.currentTimeMillis() + 250;
                while (head == tail) {
                    if (closed) return -1;
                    long w = end - System.currentTimeMillis();
                    if (w <= 0) throw new java.net.SocketTimeoutException();
                    try { lock.wait(w); } catch (InterruptedException e) { throw new IOException("stopped"); }
                }
                int b = ring[tail] & 255; tail = (tail + 1) % ring.length; return b;
            }
        }
        @Override public int available() { synchronized (lock) { return (head - tail + ring.length) % ring.length; } }
    };

    final OutputStream out = new OutputStream() {
        private final ByteArrayOutputStream pending = new ByteArrayOutputStream();
        @Override public void write(int b) { pending.write(b); }
        @Override public void write(byte[] b, int off, int len) { pending.write(b, off, len); }
        @Override public void flush() throws IOException {
            byte[] all = pending.toByteArray(); pending.reset();
            for (int i = 0; i < all.length; i += 20) {      // default BLE packet: 20 bytes
                byte[] part = java.util.Arrays.copyOfRange(all, i, Math.min(all.length, i + 20));
                if (closed) throw new IOException("Bluetooth LE link dropped");
                opDone = false;
                tx.setValue(part);
                if (!gatt.writeCharacteristic(tx)) throw new IOException("BLE write refused");
                waitOp(1000);
            }
        }
    };

    private BleLink() { }

    static BleLink open(String mac, ObdLog log) throws IOException {
        BluetoothAdapter a = BtLink.adapter();
        if (a == null || ctx == null) throw new IOException("Android can't see a Bluetooth chip");
        BleLink l = new BleLink();
        BluetoothDevice d = a.getRemoteDevice(mac);
        long t0 = System.currentTimeMillis();
        l.gatt = d.connectGatt(ctx, false, l, BluetoothDevice.TRANSPORT_LE);
        if (l.gatt == null) throw new IOException("connectGatt refused");
        try {
            l.waitState(1, 8000, "no LE connection");
            l.gatt.discoverServices();
            l.waitState(2, 8000, "services not found");
            l.pick(log);
            if (l.tx == null || l.rx == null) throw new IOException("no serial-style service on this dongle");
            l.gatt.setCharacteristicNotification(l.rx, true);
            BluetoothGattDescriptor cd = l.rx.getDescriptor(CCCD);
            if (cd != null) {
                boolean ind = (l.rx.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0;
                cd.setValue(ind ? BluetoothGattDescriptor.ENABLE_INDICATION_VALUE : BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                l.opDone = false;
                l.gatt.writeDescriptor(cd);
                l.waitOp(3000);
            }
            boolean nr = (l.tx.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0;
            l.tx.setWriteType(nr ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            log.add("Bluetooth LE linked to " + BtLink.name(d) + " (" + mac + ") · " + l.how + " · " + (System.currentTimeMillis() - t0) + " ms");
            return l;
        } catch (IOException e) {
            log.add("Bluetooth LE link failed after " + (System.currentTimeMillis() - t0) + " ms: " + e.getMessage());
            l.close();
            throw e;
        }
    }

    /** Choose the notify + write pair, preferring one service that has both; logs everything it finds. */
    private void pick(ObdLog log) {
        BluetoothGattService best = null;
        for (BluetoothGattService s : gatt.getServices()) {
            String su = s.getUuid().toString();
            log.add("  LE service " + su);
            boolean n = false, w = false;
            for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                int p = c.getProperties();
                boolean cn = (p & (BluetoothGattCharacteristic.PROPERTY_NOTIFY | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0;
                boolean cw = (p & (BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0;
                log.add("    " + c.getUuid() + (cn ? " notify" : "") + (cw ? " write" : "") + ((p & BluetoothGattCharacteristic.PROPERTY_READ) != 0 ? " read" : ""));
                n |= cn; w |= cw;
            }
            if (standard(su) || !n || !w) continue;
            if (best == null) best = s;
        }
        if (best == null) return;
        for (BluetoothGattCharacteristic c : best.getCharacteristics()) {
            int p = c.getProperties();
            if (rx == null && (p & (BluetoothGattCharacteristic.PROPERTY_NOTIFY | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0) rx = c;
            if (tx == null && (p & (BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0) tx = c;
        }
        how = "LE service " + shortId(best.getUuid());
    }

    private static boolean standard(String u) {   // generic access / attribute, device info, battery
        return u.startsWith("00001800-") || u.startsWith("00001801-") || u.startsWith("0000180a-") || u.startsWith("0000180f-");
    }

    private static String shortId(UUID u) {
        String s = u.toString();
        return s.endsWith("-0000-1000-8000-00805f9b34fb") && s.startsWith("0000") ? s.substring(4, 8).toUpperCase(java.util.Locale.UK) : s.substring(0, 8);
    }

    private void waitState(int want, long ms, String why) throws IOException {
        long end = System.currentTimeMillis() + ms;
        synchronized (lock) {
            while (state < want) {
                if (state < 0) throw new IOException("dropped (" + why + ")");
                long w = end - System.currentTimeMillis();
                if (w <= 0) throw new IOException(why);
                try { lock.wait(w); } catch (InterruptedException e) { throw new IOException("stopped"); }
            }
        }
    }

    private void waitOp(long ms) throws IOException {
        long end = System.currentTimeMillis() + ms;
        synchronized (lock) {
            while (!opDone) {
                if (closed) throw new IOException("Bluetooth LE link dropped");
                long w = end - System.currentTimeMillis();
                if (w <= 0) return;                  // carry on; some dongles never confirm
                try { lock.wait(w); } catch (InterruptedException e) { throw new IOException("stopped"); }
            }
        }
    }

    @Override public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
        synchronized (lock) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) state = Math.max(state, 1);
            else { state = -1; closed = true; }
            lock.notifyAll();
        }
    }

    @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
        synchronized (lock) { state = status == BluetoothGatt.GATT_SUCCESS ? 2 : -1; lock.notifyAll(); }
    }

    @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
        byte[] v = c.getValue();
        if (v == null) return;
        synchronized (lock) {
            for (byte b : v) { ring[head] = b; head = (head + 1) % ring.length; if (head == tail) tail = (tail + 1) % ring.length; }
            lock.notifyAll();
        }
    }

    @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) { done(); }
    @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) { done(); }

    private void done() { synchronized (lock) { opDone = true; lock.notifyAll(); } }

    @Override public void close() {
        synchronized (lock) { closed = true; lock.notifyAll(); }
        try { if (gatt != null) { gatt.disconnect(); gatt.close(); } } catch (Throwable ignored) { }
    }
}
