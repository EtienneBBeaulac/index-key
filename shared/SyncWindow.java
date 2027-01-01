package io.github.etiennebbeaulac.indexkey;

/** Only validated, in-order samples from the one paired ring enter this reducer. */
sealed interface SyncWindow {
    int QUIET_MS=3700;
    int MAX_LATE_MS=450;
    record Idle() implements SyncWindow {}
    record Recording() implements SyncWindow {}
    record Waiting(int count,long deadline) implements SyncWindow {}
    record Finished(int count) implements SyncWindow {}
    enum Due { WAIT, CONNECT, EXPIRED }

    default SyncWindow observe(Gesture.Reading sample,long now) {
        if(sample.down()) return this instanceof Recording?this:new Recording();
        int n=sample.count();
        if((this instanceof Waiting w && n==w.count()) ||
           (this instanceof Finished f && n==f.count())) return this;
        if(now-sample.time()>Gesture.MAX_AGE_MS) return new Finished(n);
        return new Waiting(n,sample.time()+QUIET_MS);
    }
    static Due due(Waiting pending,long now) {
        long delay=now-pending.deadline();
        if(delay<0) return Due.WAIT;
        return delay<=MAX_LATE_MS?Due.CONNECT:Due.EXPIRED;
    }
}
