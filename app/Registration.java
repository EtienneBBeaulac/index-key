package io.github.etiennebbeaulac.indexkey;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;
import java.util.List;
import java.util.stream.IntStream;

/** Persist only the scan window across service and process restarts in this boot. */
final class Registration {
    static long reserve(Context context) {
        var store=context.getSharedPreferences("registration",0);
        int boot=Settings.Global.getInt(context.getContentResolver(),Settings.Global.BOOT_COUNT,-1);
        List<Long> history=boot==store.getInt("boot",-1)?
            IntStream.range(0,store.getInt("count",0)).mapToObj(i->store.getLong("t"+i,0)).toList():List.of();
        var decision=new ScanBudget(history).attempt(SystemClock.elapsedRealtime());
        if(decision instanceof ScanBudget.Delay wait) return wait.millis();
        var times=((ScanBudget.Start)decision).next().starts();
        var edit=store.edit().clear().putInt("boot",boot).putInt("count",times.size());
        for(int i=0;i<times.size();i++) edit.putLong("t"+i,times.get(i));
        edit.apply();
        return 0;
    }
}
