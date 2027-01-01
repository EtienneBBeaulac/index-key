package io.github.etiennebbeaulac.indexkey;

import android.bluetooth.BluetoothAdapter;
import android.content.*;
import android.util.Log;
import java.util.Optional;

/** Restoring a listener requires both the selected player and the original bond. */
public final class Startup extends BroadcastReceiver {
    static final String RESUME="RESUME_DIRECT";
    private static final String STORE="listening", ACTIVE="active", PREFERRED="preferred";
    record Resume(Listener.Session session,String address) {}
    static Optional<Resume> armed(Context c) {
        String[] parts=c.getSharedPreferences(STORE,0).getString(ACTIVE,"").split("/",2);
        if(parts.length!=2 || !BluetoothAdapter.checkBluetoothAddress(parts[1])) return Optional.empty();
        return Listener.Session.parse(parts[0]).filter(Listener.Session::direct).map(s->new Resume(s,parts[1]));
    }
    static Listener.Session preferred(Context c) {
        return Listener.Session.parse(c.getSharedPreferences(STORE,0).getString(PREFERRED,""))
            .orElse(Listener.Session.MEDIA_FAST);
    }
    static void remember(Context c,Listener.Session s,String address) {
        if(s==Listener.Session.PREVIEW) return;
        if(!s.direct()) RingCheckpoint.forget(c);
        c.getSharedPreferences(STORE,0).edit().putString(PREFERRED,s.name())
            .putString(ACTIVE,s.direct()?s.name()+"/"+address:null).apply();
    }
    static void stop(Context c) {
        RingCheckpoint.forget(c);
        c.getSharedPreferences(STORE,0).edit().remove(ACTIVE).apply();
    }
    @Override public void onReceive(Context c,Intent i) {
        if(!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) || armed(c).isEmpty()) return;
        try {
            c.startForegroundService(new Intent(c,Listener.class).setAction(RESUME));
        } catch (IllegalStateException|SecurityException ex) {
            Log.w("IndexKey","Android prevented startup. Open Index Key to restart.");
        }
    }
}
