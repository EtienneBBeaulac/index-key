package io.github.etiennebbeaulac.indexkey;

import android.bluetooth.*;
import android.content.Context;
import android.os.*;
import java.util.function.LongConsumer;

/** A short connection to the bonded Index gives Pebble a chance to sync on ACL_CONNECTED.
 * No services are discovered and no application data is read or written on this connection.
 */
final class DelayedLink {
    private static final int CONNECT_MS=5600, LEASE_MS=2100, RETRY_MS=800;
    private enum Attempt { INITIAL, RETRY }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Context context;
    private final BluetoothDevice ring;
    private final LongConsumer awake;
    private SyncWindow window=new SyncWindow.Idle();
    private BluetoothGatt link;
    private boolean connected;
    private int attempts, established, failures, interrupted, expired;
    DelayedLink(Context context,BluetoothDevice ring,LongConsumer awake) {
        this.context=context;
        this.ring=ring;
        this.awake=awake;
    }
    void sample(Gesture.Reading r) {
        long now=SystemClock.elapsedRealtime();
        SyncWindow next=window.observe(r,now);
        if(next==window) return;
        if(link!=null) interrupted++;
        clear();
        window=next;
        if(next instanceof SyncWindow.Waiting w) {
            awake.accept(SyncWindow.QUIET_MS+500);
            schedule(w,now);
        }
    }
    private void schedule(SyncWindow.Waiting w,long now) {
        main.postDelayed(()->{
            if(window!=w) return;
            long t=SystemClock.elapsedRealtime();
            switch(SyncWindow.due(w,t)) {
                case WAIT -> schedule(w,t);
                case EXPIRED -> { expired++; window=new SyncWindow.Finished(w.count()); }
                case CONNECT -> {
                    window=new SyncWindow.Finished(w.count());
                    connect(Attempt.INITIAL);
                }
            }
        },Math.max(0,w.deadline()-now));
    }
    private void connect(Attempt attempt) {
        attempts++;
        awake.accept(CONNECT_MS+500);
        try {
            link=ring.connectGatt(context,false,new BluetoothGattCallback(){
                @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state) {
                    main.post(()->changed(g,status,state,attempt));
                }
            },BluetoothDevice.TRANSPORT_LE);
            if(link==null) { failed(attempt); return; }
            BluetoothGatt pending=link;
            main.postDelayed(()->{ if(link==pending && !connected) failed(attempt); },CONNECT_MS);
        } catch(IllegalStateException|SecurityException ex) {
            failures++;
            clear();
        }
    }
    private void changed(BluetoothGatt g,int status,int state,Attempt attempt) {
        if(g!=link) return;
        if(status!=BluetoothGatt.GATT_SUCCESS || state==BluetoothProfile.STATE_DISCONNECTED) {
            if(connected) clear(); else failed(attempt);
        } else if(state==BluetoothProfile.STATE_CONNECTED && !connected) {
            connected=true;
            established++;
            awake.accept(LEASE_MS+400);
            main.postDelayed(()->{ if(link==g) clear(); },LEASE_MS);
        }
    }
    private void failed(Attempt attempt) {
        failures++;
        clear();
        if(attempt==Attempt.INITIAL) {
            awake.accept(RETRY_MS+400);
            main.postDelayed(()->connect(Attempt.RETRY),RETRY_MS);
        }
    }
    private void clear() {
        main.removeCallbacksAndMessages(null);
        BluetoothGatt old=link;
        link=null;
        connected=false;
        if(old!=null) {
            try { old.close(); }
            catch(IllegalStateException|SecurityException ex) { failures++; }
        }
    }
    void reset() {
        clear();
        window=new SyncWindow.Idle();
    }
    String summary() {
        return "Link="+(link==null?window.getClass().getSimpleName():connected?"Connected":"Connecting")+
            " attempts="+attempts+" established="+established+" errors="+failures+
            " interrupted="+interrupted+" expired="+expired;
    }
}
