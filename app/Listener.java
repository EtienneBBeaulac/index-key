package io.github.etiennebbeaulac.indexkey;

import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.media.AudioManager;
import android.os.*;
import android.view.KeyEvent;
import java.util.*;
import java.util.function.Consumer;

public final class Listener extends Service implements Radio.Sink {
    enum Scan { LISTENING, WAITING, RETRYING, FAILED }
    enum Session {
        PREVIEW("Test only"),
        BOOK_SHORT("Absorb · Short click"),
        BOOK_DIRECT("Absorb · Direct"),
        BOOK_FAST("Absorb · First press"),
        MEDIA_SHORT("Android · Short click"),
        MEDIA_DIRECT("Android · Direct"),
        MEDIA_FAST("Android · First press");
        final String label;
        Session(String label) { this.label=label; }
        static Optional<Session> parse(String action) {
            return Arrays.stream(values()).filter(s->s.name().equals(action)).findFirst();
        }
        boolean direct() { return this==BOOK_DIRECT || this==MEDIA_DIRECT; }
        boolean books() { return this==BOOK_SHORT || this==BOOK_FAST || this==BOOK_DIRECT; }
        boolean shortClick() { return this==MEDIA_SHORT || this==BOOK_SHORT; }
        boolean usesBackup() { return this!=PREVIEW && !shortClick(); }
        boolean accepts(Gesture.Mode m) {
            return switch(this) {
                case PREVIEW -> false;
                case BOOK_SHORT, MEDIA_SHORT -> m==Gesture.Mode.SHORT_ONLY;
                case BOOK_FAST, BOOK_DIRECT, MEDIA_FAST, MEDIA_DIRECT -> m==Gesture.Mode.FIRST_PRESS;
            };
        }
    }
    record ViewState(Session session,Scan scan,String note,int commands,int packets,int fast,int shortClicks,int fromRelease,int recovered,ClickServer.Status backup) {}
    final class Local extends Binder {
        void watch(Consumer<ViewState> listener) { render=listener; publish(); }
        void unwatch() { render=null; }
        void stop() { Startup.stop(Listener.this); finish("Stopped"); }
    }
    private final class Active implements ClickServer.Sink {
        Session session;
        long enabledAt=SystemClock.elapsedRealtime();
        final BluetoothAdapter adapter;
        final BluetoothDevice ring;
        Radio radio;
        final DelayedLink delayed;
        final RingCheckpoint checkpoint;
        int resumed;
        Scan scan=Scan.WAITING;
        int retry;
        final Runnable rescan=this::scan;
        private static final int[] BACKOFF_MS={5000,35000,90000};
        final Recognizer fast=new Recognizer(Gesture.Mode.FIRST_PRESS,t->match(Gesture.Mode.FIRST_PRESS,t));
        final Recognizer click=new Recognizer(Gesture.Mode.SHORT_ONLY,t->match(Gesture.Mode.SHORT_ONLY,t));
        int packets, fastCount, shortCount, fromRelease;
        Book book;
        ClickServer server;
        long lastPacket;
        void syncServer() {
            boolean needed=scan==Scan.LISTENING && !session.shortClick();
            if(needed && server==null) {
                server=new ClickServer(Listener.this,this);
                server.start();
            } else if(!needed && server!=null) {
                server.close();
                server=null;
                backup=ClickServer.Status.OFF;
            }
        }
        ClickServer.Status backup=ClickServer.Status.OFF;
        Reconcile reconcile=new Reconcile(enabledAt);
        int recovered, matched, discarded, dispatched, confirmed, reversed, failed, cancelled;
        Book.Result last;
        @Override public void status(ClickServer.Status state) {
            if(active!=this) return;
            backup=state;
            publish();
        }
        @Override public void event(Reconcile.Receipt receipt) {
            if(active!=this) return;
            if(scan!=Scan.LISTENING || session.shortClick() || !paired()) {
                discarded++; publish(); return;
            }
            backup=ClickServer.Status.LISTENING;
            switch(reconcile.confirm(receipt)) {
                case RECOVERED -> {
                    recovered++;
                    fast.credit(receipt.release());
                    if(session.direct() && fast.last()!=null) checkpoint.save(fast.last().completed());
                    if(session.usesBackup()) dispatch(this,receipt.arrival());
                    else if(session==Session.PREVIEW) note="Click recovered from Pebble";
                }
                case MATCHED -> matched++;
                case SUPERSEDED, DUPLICATE, EXPIRED -> discarded++;
                case RADIO -> throw new AssertionError();
            }
            publish();
        }
        Active(Session session,BluetoothAdapter adapter,BluetoothDevice ring) {
            this.session=session;
            this.adapter=adapter;
            this.ring=ring;
            checkpoint=new RingCheckpoint(Listener.this,ring);
            delayed=new DelayedLink(Listener.this,ring,Listener.this::keepAwake);
        }
        boolean paired() {
            try { return adapter.isEnabled() && Radio.ring(adapter).filter(ring::equals).isPresent(); }
            catch(SecurityException|IllegalStateException ignored) { return false; }
        }
        void closeScan() {
            lastPacket=0;
            if(server!=null) {server.close(); server=null; backup=ClickServer.Status.OFF;}
            delayed.reset();
            timer.removeCallbacks(rescan);
            if(radio==null) return;
            try { radio.close(); } catch(IllegalStateException|SecurityException ignored) { /* Adapter gone. */ }
            radio=null;
        }
        void suspend() {
            closeScan();
            scan=Scan.WAITING;
            retry=0;
            fast.reset(); click.reset();
            if(book!=null) { book.close(); book=null; }
            update("Waiting for Bluetooth");
            startForeground(1,notification(session));
        }
        void resume() {
            if(scan!=Scan.WAITING) return;
            enabledAt=SystemClock.elapsedRealtime();
            reconcile=new Reconcile(enabledAt);
            scan();
            if(active==this) startForeground(1,notification(session));
        }
        void scan() {
            if(active!=this) return;
            try {
                if(!adapter.isEnabled()) { suspend(); return; }
                if(Radio.ring(adapter).filter(ring::equals).isEmpty()) {
                    unavailable("Waiting for the paired Index"); return;
                }
                long delay=Registration.reserve(Listener.this);
                if(delay>0) {
                    scan=Scan.RETRYING;
                    update("Android scan limit · Retrying in "+((delay+999)/1000)+" s");
                    startForeground(1,notification(session));
                    timer.postDelayed(rescan,delay);
                    return;
                }
                radio=new Radio(adapter,ring,Listener.this,false);
                scan=Scan.LISTENING;
                update("Listening for the ring");
                startForeground(1,notification(session));
                radio.start();
                syncServer();
            } catch(IllegalStateException ex) { unavailable("Scanner unavailable"); }
              catch(SecurityException ex) { finish("Check Nearby devices permission"); }
        }
        void unavailable(String reason) {
            closeScan();
            if(retry<BACKOFF_MS.length) {
                scan=Scan.RETRYING;
                int delay=BACKOFF_MS[retry++];
                timer.postDelayed(rescan,delay);
                update(reason+" · Retrying in "+delay/1000+" s");
            } else {
                scan=Scan.FAILED;
                update(reason+" · Restart listening to retry");
            }
            startForeground(1,notification(session));
        }
        void shutdown() {
            fast.close(); click.close();
            if(book!=null) book.close();
            closeScan();
        }
    }
    private Active active;
    private Consumer<ViewState> render;
    static final String READY="Pair one ring in Pebble and turn off its click actions. Then start audio in your player.";
    private String note=READY;
    private ViewState previous=new ViewState(null,Scan.WAITING,note,0,0,0,0,0,0,ClickServer.Status.OFF);
    private PowerManager.WakeLock wake;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private long awakeUntil;
    private final Runnable release=()->{ if(wake!=null && wake.isHeld()) wake.release(); };
    private final BroadcastReceiver bluetooth=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            if(active==null) return;
            if(BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(i.getAction())) {
                if(active.scan==Scan.LISTENING && !active.paired()) {
                    Startup.stop(Listener.this);
                    finish("Pair one Index, then start again");
                }
                return;
            }
            if(!BluetoothAdapter.ACTION_STATE_CHANGED.equals(i.getAction())) return;
            switch(i.getIntExtra(BluetoothAdapter.EXTRA_STATE,0)) {
                case BluetoothAdapter.STATE_TURNING_OFF,BluetoothAdapter.STATE_OFF -> active.suspend();
                case BluetoothAdapter.STATE_ON -> active.resume();
            }
        }
    };
    @Override public IBinder onBind(Intent i) { return new Local(); }
    @Override public void onCreate() {
        IntentFilter filter=new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        registerReceiver(bluetooth,filter,RECEIVER_EXPORTED);
        wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"IndexKey:click");
        wake.setReferenceCounted(false);
    }
    private void keepAwake(long ms) {
        long now=SystemClock.elapsedRealtime();
        if(wake.isHeld() && awakeUntil>=now+ms) return;
        awakeUntil=now+ms;
        timer.removeCallbacks(release);
        wake.acquire(ms+300);
        timer.postDelayed(release,ms);
    }
    private void publish() {
        if (active!=null) previous=new ViewState(active.session,active.scan,note,active.dispatched,active.packets,active.fastCount,active.shortCount,active.fromRelease,active.recovered,active.backup);
        if (render!=null) render.accept(previous);
    }
    @Override protected void dump(java.io.FileDescriptor fd,java.io.PrintWriter out,String[] args) {
        ViewState state=previous;
        out.println("Index Key session="+state.session()+" passive="+Radio.passiveAvailable()+
            " packets="+state.packets()+" first="+state.fast()+" short="+state.shortClicks()+" inferred="+state.fromRelease());
        Active a=active;
        if(a!=null) out.println("Backup="+a.backup+" recovered="+a.recovered+" matched="+a.matched+
            " discarded="+a.discarded+" dispatched="+a.dispatched+" confirmed="+a.confirmed);
        if(a!=null && a.session.direct()) {
            out.println(a.delayed.summary()+" restored="+a.resumed);
            long age=a.lastPacket==0?-1:SystemClock.elapsedRealtime()-a.lastPacket;
            out.println("Direct primary="+getSystemService(UserManager.class).isSystemUser()+" session="+a.session+" scan="+a.scan+" ageMs="+age);
        }
        if(a!=null) out.println("Scan="+a.scan+" reversed="+a.reversed+" failed="+a.failed+" cancelled="+a.cancelled+
            (a.last==null?"":" last="+a.last.outcome()+" sendMs="+a.last.sendMs()+" totalMs="+a.last.totalMs()));
    }
    private void update(String text) { note=text; publish(); }
    private Notification notification(Session session) {
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("listener","Button listener",NotificationManager.IMPORTANCE_LOW));
        PendingIntent view=PendingIntent.getActivity(this,0,new Intent(this,Home.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,Listener.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,"listener").setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Index Key · "+session.label)
            .setContentText(active!=null && active.scan==Scan.WAITING?"Waiting for Bluetooth":
                active!=null && active.scan!=Scan.LISTENING?note:
                session==Session.PREVIEW?"Counting signals without playback":
                session.direct()?"Listening · Pebble sync after quiet":"Listening for Play/Pause")
            .setContentIntent(view).setOngoing(true).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).build();
    }
    @Override public int onStartCommand(Intent i,int flags,int id) {
        if(i==null || "STOP".equals(i.getAction())) { Startup.stop(this); finish("Stopped"); return START_NOT_STICKY; }
        boolean restore=Startup.RESUME.equals(i.getAction()) || (flags & START_FLAG_REDELIVERY)!=0;
        var saved=Startup.armed(this);
        Session session=restore?saved.map(Startup.Resume::session).orElse(null):Session.parse(i.getAction()).orElse(null);
        if(session==null) {
            if(active==null) stopSelf();
            return START_NOT_STICKY;
        }
        try {
            if(active!=null) {
                if(active.session==Session.PREVIEW && active.scan==Scan.LISTENING && session!=Session.PREVIEW) {
                    // Keep the scan and its baseline. Queued preview gestures stay silent.
                    startForeground(1,notification(session));
                    active.enabledAt=SystemClock.elapsedRealtime();
                    active.reconcile=new Reconcile(active.enabledAt);
                    active.lastPacket=0;
                    active.click.reset();
                    active.session=session;
                    active.syncServer();
                    Startup.remember(this,session,active.ring.getAddress());
                    update(active.packets==0 ? "Waiting for first ring signal" : "Listening with the current count");
                }
                return active.session.direct() ? START_REDELIVER_INTENT : START_NOT_STICKY;
            }
            startForeground(1,notification(session));
            BluetoothAdapter adapter=getSystemService(BluetoothManager.class).getAdapter();
            if(adapter==null || (!restore && !adapter.isEnabled())) { finish("Turn on Bluetooth first"); return START_NOT_STICKY; }
            Optional<BluetoothDevice> device=restore?saved.map(r->adapter.getRemoteDevice(r.address())):Radio.ring(adapter);
            if(device.isEmpty()) { finish("Pair one Pebble Index in Pebble first"); return START_NOT_STICKY; }
            active=new Active(session,adapter,device.get());
            active.resume();
            if(active!=null) { Startup.remember(this,session,active.ring.getAddress()); }
        } catch(SecurityException|IllegalStateException ex) { finish("Check Nearby devices permission and Bluetooth"); }
        return active!=null && session.direct() ? START_REDELIVER_INTENT : START_NOT_STICKY;
    }
    @Override public void seen(byte[] data,long t) {
        Active a=active;
        if(a==null) return;
        if(t>a.enabledAt && t<=SystemClock.elapsedRealtime()) a.lastPacket=t;
        a.retry=0;
        a.packets++;
        if (a.packets==1) note="Ring detected · Count ready";
        if (a.click.pressed() && (data[5]&Gesture.RECORDING)==0) keepAwake(Gesture.QUIET_MS+300);
        Gesture.Reading before=a.fast.last();
        if(a.session.direct() && before==null && t>a.enabledAt) {
            var previous=a.checkpoint.prior();
            a.resumed=previous.isPresent()?1:0;
            a.fast.resume(data,t,previous);
        } else a.fast.accept(data,t);
        a.reconcile.observeRelease(before,a.fast.last());
        if(a.session.direct() && a.fast.last()!=before && t>a.enabledAt) {
            var sample=a.fast.last();
            if(before==null || before.completed()!=sample.completed()) a.checkpoint.save(sample.completed());
            a.delayed.sample(sample);
        }
        a.click.accept(data,t);
        publish();
    }
    private void match(Gesture.Mode mode,long t) {
        Active a=active;
        if(a==null) return;
        if(mode==Gesture.Mode.SHORT_ONLY) a.shortCount++;
        else {
            a.fastCount++;
            if(!a.fast.pressed()) a.fromRelease++;
            if(a.reconcile.radio(t,!a.fast.pressed())!=Reconcile.Result.RADIO) {
                a.discarded++;
                return;
            }
        }
        if(a.session==Session.PREVIEW) {
            update(mode==Gesture.Mode.SHORT_ONLY?"Short click detected":
                a.fast.pressed()?"Press detected":"Click inferred from release");
            return;
        }
        if(!a.session.accepts(mode) || t<=a.enabledAt) return;
        dispatch(a,t);
    }
    private void dispatch(Active a,long t) {
        if(t<=a.enabledAt) return;
        AudioManager audio=getSystemService(AudioManager.class);
        if (audio.getMode()!=AudioManager.MODE_NORMAL) { update("Skipped during call or audio chat"); return; }
        switch(a.session) {
        case PREVIEW -> { return; }
        case BOOK_DIRECT, BOOK_SHORT, BOOK_FAST -> {
            a.dispatched++;
            keepAwake(2100);
            if(a.book!=null && a.book.available()) {
                if(a.book.busy()) a.reversed++;
                a.book.again(t);
                return;
            }
            a.book=new Book(this,Book.Command.TOGGLE,result->{
                if(active!=a) return;
                a.last=result;
                switch(result.outcome()) {
                    case CONFIRMED -> a.confirmed++;
                    case CANCELLED -> a.cancelled++;
                    case FAILED -> a.failed++;
                    case INSPECTED -> throw new AssertionError();
                }
                update(result.detail()+"  ·  "+result.totalMs()+" ms from signal");
            });
            a.book.start(t);
        }
        case MEDIA_SHORT, MEDIA_FAST, MEDIA_DIRECT -> {
            a.dispatched++;
            long now=SystemClock.uptimeMillis();
            for (int action:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP})
                audio.dispatchMediaKeyEvent(new KeyEvent(now,now,action,KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,0));
            update("Sent Play/Pause to Android");
        }
        }
    }
    @Override public void fail(String message) {
        if(active!=null) active.unavailable(message);
    }
    private void finish(String message) {
        if(active!=null) { active.shutdown(); active=null; }
        timer.removeCallbacksAndMessages(null);
        release.run();
        previous=new ViewState(null,Scan.WAITING,message,previous.commands(),previous.packets(),previous.fast(),previous.shortClicks(),previous.fromRelease(),previous.recovered(),ClickServer.Status.OFF);
        publish();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    @Override public void onDestroy() {
        unregisterReceiver(bluetooth);
        if(active!=null) finish("Stopped");
        super.onDestroy();
    }
}
