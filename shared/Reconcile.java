package io.github.etiennebbeaulac.indexkey;

import java.util.*;

/** Main thread only. Release is the ring time converted to the elapsed clock, and can be rounded. */
final class Reconcile {
    enum Result { RADIO, RECOVERED, MATCHED, DUPLICATE, EXPIRED, SUPERSEDED }
    record Receipt(UUID delivery,long release,long arrival) {}
    record Report(long time,boolean inferred,long lastPossibleRelease) {
        private static final int CLOCK_SLOP_MS=100;
        Report(long time,boolean inferred) {
            this(time,inferred,time+(inferred?CLOCK_SLOP_MS:Gesture.MAX_SHORT_MS));
        }
        boolean couldMatch(long release) {
            // A down report normally precedes release. A release-only scan may arrive much later.
            return release<=lastPossibleRelease() && time<=release+(inferred?2400:1200);
        }
        Report releasedBy(long observed) {
            return new Report(time,inferred,Math.min(lastPossibleRelease,observed+CLOCK_SLOP_MS));
        }
    }
    static final long LIMIT=8000;
    private final ArrayDeque<Report> pending=new ArrayDeque<>();
    private final ArrayDeque<Receipt> seen=new ArrayDeque<>();
    private final long enabled;
    private long newestRelease=Long.MIN_VALUE;
    private long recoveredAt=Long.MIN_VALUE;
    private Report latestRadio;
    Reconcile(long enabled) { this.enabled=enabled; }
    private void trim(long now) {
        while(!pending.isEmpty() && pending.peekFirst().time()<now-LIMIT-2500) pending.removeFirst();
        while(!seen.isEmpty() && seen.peekFirst().arrival()<now-2*LIMIT) seen.removeFirst();
    }
    Result radio(long t,boolean inferred) {
        trim(t);
        if(t<=enabled) return Result.EXPIRED;
        // A new press after the signed release is distinct, even if delivery was slow.
        if(t<=recoveredAt || (inferred && t<=recoveredAt+Gesture.MAX_AGE_MS)) return Result.DUPLICATE;
        latestRadio=new Report(t,inferred);
        pending.addLast(latestRadio);
        return Result.RADIO;
    }
    // Tighten the overlap window only when both edges of the same tap were observed.
    void observeRelease(Gesture.Reading before,Gesture.Reading after) {
        if(latestRadio==null || latestRadio.inferred() || before==null || after==null ||
           !before.down() || after.down() || before.completed()!=after.completed() ||
           before.fingerprint()!=after.fingerprint() || before.time()<latestRadio.time()) return;
        Report next=latestRadio.releasedBy(after.time());
        if(latestRadio.equals(pending.peekLast())) {
            pending.removeLast();
            pending.addLast(next);
        }
        latestRadio=next;
    }
    Result confirm(Receipt event) {
        long t=event.release(), now=event.arrival();
        trim(now);
        if(t<=enabled || t<now-LIMIT || t>now+700) return Result.EXPIRED;
        for(Receipt prior:seen)
            if(prior.delivery().equals(event.delivery()) || Math.abs(prior.release()-t)<350)
                return Result.DUPLICATE;
        if(seen.size()>=64) return Result.EXPIRED;
        seen.addLast(event);
        Report nearest=null;
        for(Report p:pending) {
            if(!p.couldMatch(t)) continue;
            if(nearest==null || Math.abs(p.time()-t)<Math.abs(nearest.time()-t)) nearest=p;
        }
        // With no firmware timestamp Pebble can use the delivery time.
        if(nearest==null && Math.abs(now-t)<400 && !pending.isEmpty() && pending.peekLast().time()>=now-LIMIT)
            nearest=pending.peekLast();
        if(nearest!=null) {
            pending.remove(nearest);
            newestRelease=Math.max(newestRelease,t);
            return Result.MATCHED;
        }
        // Compare two release stamps on the same clock. Comparing the second release to the
        // first HTTP arrival loses independent taps delivered close together.
        if(t<=newestRelease) return Result.SUPERSEDED;
        if(latestRadio!=null && (t<=latestRadio.lastPossibleRelease() || now<=latestRadio.time()+Gesture.GROUP_MS))
            return Result.SUPERSEDED;
        recoveredAt=now;
        newestRelease=t;
        return Result.RECOVERED;
    }
}
