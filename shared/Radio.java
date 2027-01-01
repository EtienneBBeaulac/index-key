package io.github.etiennebbeaulac.indexkey;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.os.*;
import android.util.Log;
import java.util.*;

final class Radio extends ScanCallback {
    static final int COMPANY = 0x0eea;
    interface Sink {
        void seen(byte[] payload, long timeMs);
        void fail(String message);
    }
    static Optional<BluetoothDevice> ring(BluetoothAdapter adapter) {
        List<BluetoothDevice> rings = adapter.getBondedDevices().stream()
                .filter(device -> {
                    String name=device.getName();
                    return name!=null && name.startsWith("Pebble Index ");
                }).toList();
        return rings.size() == 1 ? Optional.of(rings.get(0)) : Optional.empty();
    }
    private final BluetoothLeScanner scanner;
    private final BluetoothDevice device;
    private final Sink sink;
    private final boolean debug;
    private boolean closed;
    Radio(BluetoothAdapter adapter, BluetoothDevice device, Sink sink, boolean debug) {
        this.scanner = adapter.getBluetoothLeScanner();
        this.device = device;
        this.sink = sink;
        this.debug = debug;
    }
    static boolean passiveAvailable() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
                Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1;
    }
    static ScanSettings settings() {
        ScanSettings.Builder builder=new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).setReportDelay(0);
        // A short press may end before Android can collect the scan response.
        if(passiveAvailable()) builder.setScanType(ScanSettings.SCAN_TYPE_PASSIVE);
        return builder.build();
    }
    void start() {
        if (scanner == null) { sink.fail("Turn on Bluetooth"); return; }
        ScanFilter filter = new ScanFilter.Builder().setDeviceAddress(device.getAddress()).build();
        scanner.startScan(List.of(filter), settings(), this);
    }
    void close() {
        closed=true;
        if (scanner != null) scanner.stopScan(this);
    }
    @Override public void onScanFailed(int code) { if(!closed) sink.fail("Scan error " + code); }
    @Override public void onScanResult(int type, ScanResult result) {
        if(closed) return;
        ScanRecord rec = result.getScanRecord();
        if (rec == null) return;
        byte[] bytes = rec.getManufacturerSpecificData(COMPANY);
        if (bytes == null || bytes.length != 6) return;
        boolean paired = device.equals(result.getDevice());
        long t = result.getTimestampNanos()/1_000_000;
        if (debug) Log.i("IndexProbe", "ADV paired=" + paired + " ms=" + t +
            " age=" + (SystemClock.elapsedRealtime()-t) + " n=" + (bytes[4]&255) +
            " flags=" + (bytes[5]&255) + " rssi=" + result.getRssi());
        if (paired) sink.seen(bytes,t);
    }
}
