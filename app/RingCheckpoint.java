package io.github.etiennebbeaulac.indexkey;

import android.bluetooth.BluetoothDevice;
import android.content.*;
import java.util.OptionalInt;

/** Persist one completed step for this paired ring. No history or button timestamps leave the phone. */
final class RingCheckpoint {
    private static final String FILE="last_ring", DEVICE="bond", COUNT="completed", SAVED="observed";
    private static final long LIMIT_MS=24*60*60*1000L;
    private final SharedPreferences store;
    private final BluetoothDevice ring;
    RingCheckpoint(Context c,BluetoothDevice ring) {
        store=c.getSharedPreferences(FILE,0);
        this.ring=ring;
    }
    static void forget(Context c) { c.getSharedPreferences(FILE,0).edit().clear().apply(); }
    OptionalInt prior() {
        if(!ring.getAddress().equals(store.getString(DEVICE,""))) return OptionalInt.empty();
        long age=System.currentTimeMillis()-store.getLong(SAVED,0);
        int n=store.getInt(COUNT,-1);
        return age>=0 && age<=LIMIT_MS && n>=0 && n<=255 ? OptionalInt.of(n):OptionalInt.empty();
    }
    void save(int n) {
        store.edit().putString(DEVICE,ring.getAddress()).putInt(COUNT,n)
            .putLong(SAVED,System.currentTimeMillis()).apply();
    }
}
