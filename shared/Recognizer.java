package io.github.etiennebbeaulac.indexkey;
import android.os.*;
import java.util.function.LongConsumer;

final class Recognizer {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final LongConsumer action;
    private Gesture gesture;
    Recognizer(Gesture.Mode mode, LongConsumer action) {
        this.gesture=new Gesture(mode);
        this.action=action;
    }
    void accept(byte[] frame,long ms) {
        advance(gesture.packet(frame,ms,SystemClock.elapsedRealtime()));
    }
    void resume(byte[] frame,long ms,java.util.OptionalInt prior) {
        advance(gesture.packet(frame,ms,SystemClock.elapsedRealtime(),prior));
    }
    Gesture.Reading last() { return gesture.last; }
    boolean pressed() { return gesture.last!=null && gesture.last.down(); }
    void credit(long release) { gesture=gesture.credit(release); }
    void reset() { close(); gesture=new Gesture(gesture.mode); }
    void close() { handler.removeCallbacksAndMessages(null); }
    private void advance(Gesture.Decision decision) {
        if(gesture==decision.next()) return;
        gesture=decision.next();
        close();
        if(gesture.state instanceof Gesture.Waiting) {
            handler.postDelayed(()->advance(gesture.tick(SystemClock.elapsedRealtime())),
                Math.max(0,gesture.due()-SystemClock.elapsedRealtime()));
        }
        if(decision.effect()==Gesture.Effect.TOGGLE) action.accept(gesture.last.time());
    }
}
