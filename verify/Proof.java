package io.github.etiennebbeaulac.indexkey;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Runs inside the signed target. Real packets only reach preview. */
public final class Proof extends Instrumentation {
    final Bundle results=new Bundle();
    final CountDownLatch linked=new CountDownLatch(1);
    final CountDownLatch bookSeen=new CountDownLatch(1);
    final AtomicReference<Listener.ViewState> status=new AtomicReference<>();
    final ServiceConnection connection=new ServiceConnection(){
        @Override public void onServiceConnected(ComponentName name,IBinder binder) {
            local=(Listener.Local)binder;
            local.watch(s->{ status.set(s); if (s.session()==Listener.Session.PREVIEW) linked.countDown(); });
        }
        @Override public void onServiceDisconnected(ComponentName name) { local=null; }
    };
    Listener.Local local;
    Book check;
    Recognizer first,shortTap;
    final AtomicInteger immediate=new AtomicInteger(), clicks=new AtomicInteger();
    boolean previewOnly, provision, health;
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        health="true".equals(arguments.getString("health"));
        provision="true".equals(arguments.getString("provision"));
        previewOnly="true".equals(arguments.getString("previewOnly"));
        start();
    }
    @Override public void onStart() {
        Context target=getTargetContext();
        if (!Build.HARDWARE.startsWith("ranchu")) {
            finish(Activity.RESULT_CANCELED,results); return;
        }
        if (provision) {
            var preferences=target.getSharedPreferences(ClickServer.STORE,0);
            String key=preferences.getString(ClickServer.KEY,"");
            if(key.isEmpty()) {
                byte[] secret=new byte[24];
                new java.security.SecureRandom().nextBytes(secret);
                key=java.util.HexFormat.of().formatHex(secret);
                if(!preferences.edit().putString(ClickServer.KEY,key).commit()) {
                    finish(Activity.RESULT_CANCELED,results); return;
                }
            }
            results.putString("setup",key);
            finish(Activity.RESULT_OK,results);return;
        }
        boolean bound=false;
        int code=Activity.RESULT_CANCELED;
        try {
            results.putBoolean("locked",target.getSystemService(KeyguardManager.class).isKeyguardLocked());
            results.putBoolean("passive",Radio.passiveAvailable());
            Intent preview=new Intent(target,Listener.class).setAction(Listener.Session.PREVIEW.name());
            bound=target.bindService(preview,connection,Context.BIND_AUTO_CREATE);
            target.startForegroundService(preview);
            if(!linked.await(5,TimeUnit.SECONDS)) return;
            if(previewOnly) {
                Thread.sleep(2500);
                results.putString("preview",status.get().note());
                if(status.get().session()==Listener.Session.PREVIEW) code=Activity.RESULT_OK;
                return;
            }
            runOnMainSync(()->{
                check=new Book(target,Book.Command.INSPECT,s->{results.putString("reader",s.detail()); results.putLong("inspectMs",s.totalMs()); bookSeen.countDown();});
                check.start();
                first=new Recognizer(Gesture.Mode.FIRST_PRESS,t->immediate.incrementAndGet());
                shortTap=new Recognizer(Gesture.Mode.SHORT_ONLY,t->clicks.incrementAndGet());
            });
            if(!bookSeen.await(3,TimeUnit.SECONDS)) return;
            if(health) {
                long deadline=SystemClock.elapsedRealtime()+2200;
                while(status.get().backup()!=ClickServer.Status.LISTENING && SystemClock.elapsedRealtime()<deadline)
                    Thread.sleep(25);
                boolean accepted=LocalHealth.check(target);
                runOnMainSync(()->{});
                var snapshot=status.get();
                results.putString("backup",snapshot.backup().name());
                results.putBoolean("lockedAtEnd",target.getSystemService(KeyguardManager.class).isKeyguardLocked());
                if(accepted && snapshot.backup()==ClickServer.Status.TEST_OK &&
                    snapshot.session()==Listener.Session.PREVIEW && results.getString("reader","").startsWith("Connected"))
                    code=Activity.RESULT_OK;
                return;
            }
            // A known counter followed by a release alone after more than 30 s.
            emit(253,false);
            long baseline=SystemClock.elapsedRealtime();
            while(SystemClock.elapsedRealtime()-baseline<32000)
                Thread.sleep(250);
            emit(254,false);
            SystemClock.sleep(120);
            emit(254,false);
            results.putInt("afterIdle",immediate.get());
            results.putLong("afterIdleMs",SystemClock.elapsedRealtime()-baseline);
            SystemClock.sleep(1000);
            // SystemClock.sleep uses uptime. Bound CPU sleep only while this fixture
            // generates the four timed gestures. The idle probe above remains untouched.
            PowerManager.WakeLock clock=target.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"IndexKey:verification");
            clock.acquire(9500);
            try {
                int n=254;
                for(int ms:new int[]{110,150,100,1200}){
                    emit(n,true);
                    long start=SystemClock.elapsedRealtime();
                    SystemClock.sleep(ms);
                    emit(++n,false);
                    results.putLong("generated"+ms+"Ms",SystemClock.elapsedRealtime()-start);
                    SystemClock.sleep(1100);
                }
            } finally {
                if(clock.isHeld()) clock.release();
            }
            Listener.ViewState s=status.get();
            results.putString("preview",s.note());
            results.putInt("realPackets",s.packets());
            results.putInt("shortTaps",clicks.get());
            results.putInt("firstSignals",immediate.get());
            results.putBoolean("lockedAtEnd",target.getSystemService(KeyguardManager.class).isKeyguardLocked());
            if(s.session()==Listener.Session.PREVIEW && clicks.get()==3 && immediate.get()==5 && results.getInt("afterIdle")==1 &&
                results.getString("reader","").startsWith("Connected")) code=Activity.RESULT_OK;
        } catch (Exception e) {
            results.putString("failure",e.getClass().getName());
        } finally {
            runOnMainSync(()->{
                if(check!=null) check.close();
                if(first!=null) {first.close(); shortTap.close();}
                if(local!=null) {local.unwatch(); local.stop();}
            });
            if(bound) target.unbindService(connection);
            finish(code,results);
        }
    }
    void emit(int n,boolean down) {
        runOnMainSync(()->{
            byte[] frame={0,1,2,3,(byte)n,(byte)(down?32:0)};
            long t=SystemClock.elapsedRealtime();
            first.accept(frame,t);
            shortTap.accept(frame,t);
        });
    }
}
