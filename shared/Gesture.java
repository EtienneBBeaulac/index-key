package io.github.etiennebbeaulac.indexkey;

/** Packet timestamps and clock ticks share Android's elapsed-realtime time base. */
final class Gesture {
    enum Mode { SHORT_ONLY, FIRST_PRESS }
    enum Effect { NONE, TOGGLE }
    static final int QUIET_MS = 380;
    static final int MAX_SHORT_MS = 640;
    static final int GROUP_MS = 850;
    static final int REARM_MS = 580;
    static final int MAX_AGE_MS = 500;
    static final int RECORDING = 0x20;
    private static final int ECHO_STEPS = 8;
    private static final int ECHO_MS = 8000;

    sealed interface State permits Idle, Down, Waiting, Ignore {}
    record Idle() implements State {}
    record Down(long start, int count) implements State {}
    record Waiting(long release) implements State {}
    enum Guard { ACCEPTED, BLOCKED }
    record Ignore(long lastEdge,Guard reason) implements State {
        Ignore(long edge) { this(edge,Guard.BLOCKED); }
        boolean groups(Reading r,int delta) {
            // A single counter step can arrive late in one tap and early in the next.
            int guard=reason==Guard.ACCEPTED && delta==1 ? REARM_MS : GROUP_MS;
            return r.time()-lastEdge<guard;
        }
    }
    record Reading(int count, boolean down, long time, int fingerprint) {
        // A press already owns its eventual release, even if that packet is lost.
        int completed() { return (count+(down?1:0))&255; }
        static Reading from(byte[] data, long time) {
            int fingerprint=java.nio.ByteBuffer.wrap(data).getInt();
            return new Reading(data[4]&255,(data[5]&RECORDING)!=0,time,fingerprint);
        }
    }
    record Decision(Gesture next, Effect effect) {}

    final Mode mode;
    final State state;
    final Reading last;
    Gesture(Mode mode) { this(mode, new Idle(), null); }
    private Gesture(Mode mode, State state, Reading last) {
        this.mode=mode; this.state=state; this.last=last;
    }
    private Decision move(State s, Reading reading, Effect result) {
        return new Decision(new Gesture(mode,s,reading),result);
    }
    private Decision stay() { return new Decision(this,Effect.NONE); }
    private static int steps(int from, int to) { return (to-from)&255; }
    long due() { return state instanceof Waiting w ? w.release()+QUIET_MS : Long.MAX_VALUE; }
    Decision tick(long now) {
        if (now < due() || !(state instanceof Waiting w)) return stay();
        return move(new Ignore(w.release()),last,now-due()<=MAX_AGE_MS?Effect.TOGGLE:Effect.NONE);
    }
    Decision packet(byte[] data,long time,long now) {
        return packet(data,time,now,java.util.OptionalInt.empty());
    }
    Decision packet(byte[] data,long time,long now,java.util.OptionalInt prior) {
        if (data==null || data.length!=6 || time<0 || time>now+10 ||
            (last!=null && time<=last.time())) return stay();
        Reading r=Reading.from(data,time);
        if(mode==Mode.FIRST_PRESS && last==null && prior.isPresent() && time>0) {
            // A checkpoint can identify an echo or the very next release. A jump
            // remains ambiguous and must never replay a backlog.
            int delta=steps(prior.getAsInt(),r.completed());
            if(delta<=1) {
                Reading previous=new Reading(prior.getAsInt(),false,0,r.fingerprint());
                return new Gesture(mode,new Idle(),previous).packet(data,time,now);
            }
        }
        if(mode==Mode.FIRST_PRESS && last!=null && last.fingerprint()==r.fingerprint()) {
            int backwards=steps(r.completed(),last.completed());
            if(backwards==1 || (backwards>1 && backwards<=ECHO_STEPS && time-last.time()<=ECHO_MS))
                return stay();
        }
        if (now-time>MAX_AGE_MS) return move(new Ignore(now),r,Effect.NONE);
        if (mode==Mode.FIRST_PRESS) return first(r);
        if (last!=null && r.down()==last.down() && r.count()==last.count())
            return r.down()?move(state,r,Effect.NONE):stay();
        int delta=last==null ? 0 : steps(last.count(),r.count());
        if (state instanceof Ignore blocked && time-blocked.lastEdge()<GROUP_MS)
            return move(new Ignore(time),r,Effect.NONE);
        if (state instanceof Waiting) return move(new Ignore(time),r,Effect.NONE);
        if (state instanceof Down d) {
            long duration=time-d.start();
            if (!r.down() && steps(d.count(),r.count())==1 && duration<=MAX_SHORT_MS)
                return move(new Waiting(time),r,Effect.NONE);
            // Re-arm after a missing release when a later, distinct press starts.
            if (r.down() && duration>GROUP_MS && delta==1 && time-last.time()>=QUIET_MS)
                return move(new Down(time,r.count()),r,Effect.NONE);
            return move(new Ignore(time),r,Effect.NONE);
        }
        if (r.down() && (last==null || delta==0 || time-last.time()>GROUP_MS))
            return move(new Down(time,r.count()),r,Effect.NONE);
        // An orphan release can be the first half of a double click.
        if (last!=null && delta!=0) return move(new Ignore(time),r,Effect.NONE);
        return move(new Idle(),r,Effect.NONE);
    }

    // One signed recovery accounts for one missing counter step, including across wrap.
    Gesture credit(long release) {
        if(mode!=Mode.FIRST_PRESS || last==null || last.time()>=release) return this;
        Reading next=new Reading((last.completed()+1)&255,false,release,last.fingerprint());
        return new Gesture(mode,new Idle(),next);
    }

    private Decision first(Reading r) {
        if (last==null) return r.down() ? move(new Ignore(r.time(),Guard.ACCEPTED),r,Effect.TOGGLE)
                                       : move(new Idle(),r,Effect.NONE);
        // The scanner owns one bonded device for its lifetime. Silence is normal.
        // Only a fresh, consecutive change can substitute for a missed press.
        if (last.fingerprint()!=r.fingerprint())
            return move(new Ignore(r.time()),r,Effect.NONE);
        int delta=steps(last.completed(),r.completed());
        if (delta==0) return move(state,r,Effect.NONE);
        // A held recording can roll into another collection while still down.
        boolean rolling=last.down() && r.time()-last.time()<QUIET_MS;
        boolean grouped=rolling || (state instanceof Ignore i && i.groups(r,delta));
        if (grouped) return move(new Ignore(r.time()),r,Effect.NONE);
        if (!r.down() && delta!=1) return move(new Idle(),r,Effect.NONE);
        return move(new Ignore(r.time(),Guard.ACCEPTED),r,Effect.TOGGLE);
    }
}
