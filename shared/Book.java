package io.github.etiennebbeaulac.indexkey;

import android.content.*;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.view.KeyEvent;
import android.media.browse.MediaBrowser;
import android.media.session.*;
import android.os.*;
import java.util.function.Consumer;

/** One reader connection for a burst of taps. Only a pause contradicted by a transition from buffering to playback can be reasserted. */
final class Book extends MediaBrowser.ConnectionCallback {
    enum Command { INSPECT, TOGGLE }
    enum Outcome { INSPECTED, CONFIRMED, CANCELLED, FAILED }
    record Result(Outcome outcome,String detail,long totalMs,long sendMs) {}
    private enum Target {
        PLAY(PlaybackState.STATE_PLAYING, PlaybackState.ACTION_PLAY),
        PAUSE(PlaybackState.STATE_PAUSED, PlaybackState.ACTION_PAUSE);
        final int state;
        final long action;
        Target(int state,long action) { this.state=state; this.action=action; }
        Target opposite() { return this==PLAY?PAUSE:PLAY; }
    }
    private static final String READER = "com.barnabas.absorb";
    private static final int DEADLINE_MS=1800, WARM_MS=8000;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Context context;
    private final Consumer<Result> status;
    private final Command command;
    private final Runnable idle=this::close;
    private final Runnable timeout=()->fail("Reader timed out");
    private MediaBrowser browser;
    private MediaController controller;
    private Target target;
    private long started, sent, warmUntil;
    private enum Guard { NONE, PAUSE_WHILE_LOADING }
    private Guard guard=Guard.NONE;
    private boolean closed;
    private final MediaController.Callback observer = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) {
            if(closed || state==null || target==null) return;
            if(sent==0) {
                if((state.getActions() & target.action)!=0) { protectPause(state); send(); }
                return;
            }
            if(guard==Guard.PAUSE_WHILE_LOADING && state.getState()==PlaybackState.STATE_PLAYING) {
                // A late callback from an earlier session must never issue a fresh command.
                PlaybackState live=controller.getPlaybackState();
                if(live!=null && live.getState()==PlaybackState.STATE_PLAYING &&
                   (live.getActions()&PlaybackState.ACTION_PAUSE)!=0) {
                    guard=Guard.NONE;
                    send();
                }
                return;
            }
            if(state.getState()!=target.state) return;
            long now=SystemClock.elapsedRealtime();
            var result=new Result(Outcome.CONFIRMED,
                target==Target.PAUSE?"Paused":"Playing",now-started,sent-started);
            target=null;
            sent=0;
            handler.removeCallbacks(timeout);
            warmUntil=now+WARM_MS;
            handler.postDelayed(idle,WARM_MS);
            status.accept(result);
        }
        @Override public void onSessionDestroyed() { invalidate("Reader session closed"); }
    };
    Book(Context context, Command command, Consumer<Result> status) {
        this.context=context;
        this.status=status;
        this.command=command;
    }
    boolean available() {
        if(!closed && warmUntil!=0 && SystemClock.elapsedRealtime()>=warmUntil) close();
        return !closed;
    }
    boolean busy() { return !closed && warmUntil==0; }
    private void begin(long time) {
        handler.removeCallbacks(idle);
        handler.removeCallbacks(timeout);
        warmUntil=0;
        guard=Guard.NONE;
        started=time;
        sent=0;
        handler.postDelayed(timeout,DEADLINE_MS);
    }
    void start() { start(SystemClock.elapsedRealtime()); }
    void start(long time) {
        begin(time);
        Intent query = new Intent("android.media.browse.MediaBrowserService").setPackage(READER);
        ResolveInfo info=context.getPackageManager().resolveService(query,0);
        if (info==null || !info.serviceInfo.exported) { fail("Absorb service unavailable"); return; }
        ComponentName name=new ComponentName(READER,info.serviceInfo.name);
        browser=new MediaBrowser(context,name,this,null);
        try { browser.connect(); }
        catch (SecurityException|IllegalStateException e) { fail("Reader rejected connection"); }
    }
    @Override public void onConnectionFailed() { invalidate("Absorb refused browser"); }
    @Override public void onConnectionSuspended() { invalidate("Absorb disconnected"); }
    @Override public void onConnected() {
        if(closed) return;
        try {
            controller=new MediaController(context,browser.getSessionToken());
            if(!READER.equals(controller.getPackageName())) { fail("Check the reader"); return; }
            controller.registerCallback(observer,handler);
            choose();
        } catch(SecurityException|IllegalStateException e) { fail("Reader unavailable"); }
    }
    void again(long time) {
        if(closed) return;
        // Two taps before any control can be sent restore the original intention.
        if(controller==null) { end(Outcome.CANCELLED,"Two taps cancelled while connecting"); return; }
        Target previous=target;
        begin(time);
        if(previous==null) { choose(); return; }
        // A Play command may still be buffering. Invert the requested state rather than
        // interpreting the old paused state as a fresh request to play.
        target=previous.opposite();
        PlaybackState state=controller.getPlaybackState();
        if(state!=null && (state.getActions() & target.action)!=0) {
            protectPause(state);
            send();
        }
    }
    private void choose() {
        PlaybackState state=controller.getPlaybackState();
        if(state==null) { fail("Open a book in Absorb"); return; }
        if(command==Command.INSPECT) {
            end(Outcome.INSPECTED,"Connected to Absorb, state="+state.getState()+" actions="+state.getActions()); return;
        }
        target=switch(state.getState()) {
            case PlaybackState.STATE_PLAYING,PlaybackState.STATE_BUFFERING -> Target.PAUSE;
            case PlaybackState.STATE_PAUSED -> Target.PLAY;
            default -> null;
        };
        if(target==null) { fail("Start the book in Absorb first"); return; }
        if((state.getActions() & target.action)==0) {
            if(state.getState()!=PlaybackState.STATE_BUFFERING) fail("Reader control unavailable");
            return;
        }
        protectPause(state);
        send();
    }
    private void protectPause(PlaybackState state) {
        if(target==Target.PAUSE && state.getState()==PlaybackState.STATE_BUFFERING)
            guard=Guard.PAUSE_WHILE_LOADING;
    }
    private boolean buttonPause() {
        if(target!=Target.PAUSE || sent!=0) return false;
        PlaybackState state=controller.getPlaybackState();
        if(state==null || state.getState()!=PlaybackState.STATE_PLAYING) return false;
        // Absorb can treat a transport pause away from Bluetooth as a route loss
        // and suppress the next Play. Its media button path identifies a user pause.
        var media=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        var devices=context.getSystemService(AudioManager.class).getAudioDevicesForAttributes(media);
        return devices.stream().noneMatch(d->switch(d.getType()) {
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                 AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
                 AudioDeviceInfo.TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID -> true;
            default -> false;
        });
    }
    private void send() {
        long now=SystemClock.elapsedRealtime();
        if(now-started>DEADLINE_MS) { fail("Reader timed out"); return; }
        if(context.getSystemService(AudioManager.class).getMode()!=AudioManager.MODE_NORMAL) {
            fail("Skipped during call or audio chat"); return;
        }
        try {
            boolean key=buttonPause();
            if(sent==0) sent=now;
            if(key) {
                long t=SystemClock.uptimeMillis();
                boolean handled=controller.dispatchMediaButtonEvent(new KeyEvent(t,t,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_MEDIA_PAUSE,0));
                controller.dispatchMediaButtonEvent(new KeyEvent(t,t,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_MEDIA_PAUSE,0));
                if(handled) return;
            }
            switch(target) {
                case PAUSE -> controller.getTransportControls().pause();
                case PLAY -> controller.getTransportControls().play();
            }
        } catch (SecurityException|IllegalStateException ex) { fail("Reader control unavailable"); }
    }
    void close() {
        if(closed) return;
        closed=true;
        handler.removeCallbacksAndMessages(null);
        if(controller!=null) controller.unregisterCallback(observer);
        if(browser!=null) browser.disconnect();
        browser=null;
        controller=null;
    }
    private void invalidate(String message) {
        if(busy()) fail(message);
        else close();
    }
    private void fail(String message) { end(Outcome.FAILED,message); }
    private void end(Outcome outcome,String message) {
        if(closed) return;
        close();
        status.accept(new Result(outcome,message,SystemClock.elapsedRealtime()-started,sent==0?-1:sent-started));
    }
}
