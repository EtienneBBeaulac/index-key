package io.github.etiennebbeaulac.indexkey;

import android.media.browse.MediaBrowser.MediaItem;
import android.media.session.*;
import android.media.*;
import android.os.*;
import android.service.media.MediaBrowserService;
import android.util.Log;
import java.util.List;

public final class Reader extends MediaBrowserService {
    private MediaSession session;
    private boolean loading;
    private long blockPlayUntil;
    private String behavior() { return getSharedPreferences("lab",MODE_PRIVATE).getString("behavior","normal"); }
    private final Handler wait=new Handler(Looper.getMainLooper());
    @Override public void onCreate() {
        super.onCreate();
        session=new MediaSession(this,"Quiet");
        session.setCallback(new MediaSession.Callback(){
            @Override public boolean onMediaButtonEvent(android.content.Intent event) {
                android.view.KeyEvent key=event.getParcelableExtra(android.content.Intent.EXTRA_KEY_EVENT,android.view.KeyEvent.class);
                if(!"speaker".equals(behavior()) || key==null || key.getKeyCode()!=android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)
                    return super.onMediaButtonEvent(event);
                if(key.getAction()==android.view.KeyEvent.ACTION_DOWN) {
                    Log.i("LabReader","command=pause");
                    Log.i("LabReader","button route");
                    wait.postDelayed(()->setPlaying(false),400);
                }
                return true;
            }
            @Override public void onPlay() {
                Log.i("LabReader","command=play");
                wait.removeCallbacksAndMessages(null);
                if("speaker".equals(behavior()) && SystemClock.elapsedRealtime()<blockPlayUntil) {
                    Log.i("LabReader","ignored play");
                    return;
                }
                if("buffer".equals(behavior()) || "late".equals(behavior())) {
                    loading=true;
                    session.setPlaybackState(new PlaybackState.Builder()
                        .setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE)
                        .setState(PlaybackState.STATE_BUFFERING,0,0).build());
                    Log.i("LabReader","buffering");
                    wait.postDelayed(()->{loading=false;setPlaying(true);},"late".equals(behavior())?1260:3500);
                } else setPlaying(true);
            }
            @Override public void onPause() {
                Log.i("LabReader","command=pause");
                if("speaker".equals(behavior())) blockPlayUntil=SystemClock.elapsedRealtime()+5000;
                if(loading && "late".equals(behavior())) return;
                loading=false;
                wait.removeCallbacksAndMessages(null);
                setPlaying(false);
            }
        });
        setPlaying(getSharedPreferences("lab",MODE_PRIVATE).getBoolean("state",false));
        session.setActive(true);
        setSessionToken(session.getSessionToken());
    }
    @Override public int onStartCommand(android.content.Intent intent,int flags,int id) {
        if(!Build.HARDWARE.startsWith("ranchu")) { stopSelf(); return START_NOT_STICKY; }
        // Android chooses a media button target only after observing an audio stream.
        byte[] silence=new byte[32000];
        AudioTrack track=new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(new AudioFormat.Builder().setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(16000).build())
            .setBufferSizeInBytes(silence.length).setTransferMode(AudioTrack.MODE_STATIC).build();
        track.write(silence,0,silence.length);
        track.play();
        new Handler(Looper.getMainLooper()).postDelayed(track::release,1200);
        return START_NOT_STICKY;
    }
    private void setPlaying(boolean on) {
        getSharedPreferences("lab",MODE_PRIVATE).edit().putBoolean("state",on).apply();
        session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE)
            .setState(on?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,0,on?1:0).build());
        Log.i("LabReader","state="+on);
    }
    @Override public BrowserRoot onGetRoot(String client,int uid,Bundle extras) {
        if(!Build.HARDWARE.startsWith("ranchu") || !client.equals("io.github.etiennebbeaulac.indexkey")) return null;
        return new BrowserRoot("silence",null);
    }
    @Override public void onLoadChildren(String id,Result<List<MediaItem>> out) { out.sendResult(List.of()); }
    @Override public void onDestroy() { wait.removeCallbacksAndMessages(null); session.release(); super.onDestroy(); }
}
