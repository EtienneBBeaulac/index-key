package io.github.etiennebbeaulac.indexkey;
import java.util.*;

/** A single tap may surface on either channel first. Samples are reproducible. */
final class Jitter {
    record Input(long arrival, long stamp, int count, Kind kind) {}
    enum Kind { DOWN, UP, SIGNED }
    static byte[] frame(int count,boolean down) {
        return new byte[]{1,2,3,4,(byte)count,(byte)(down?32:0)};
    }
    public static void main(String[] args) {
        Random random=new Random(31297);
        int attempts=50000, extra=0, lost=0;
        for(int trial=0;trial<attempts;trial++){
            long start=360000+random.nextInt(1000);
            int count=random.nextInt(256);
            long up=start+50+random.nextInt(490);
            long delivery=up+400+random.nextInt(5800);
            long stamp=up/1000*1000+random.nextInt(10);
            var events=new ArrayList<Input>();
            if(random.nextBoolean())events.add(new Input(start+random.nextInt(80),start,count,Kind.DOWN));
            int n=random.nextInt(7);
            for(int i=0;i<n;i++) {
                long t=up+random.nextInt(5800);
                events.add(new Input(t+random.nextInt(90),t,count+1,Kind.UP));
            }
            events.add(new Input(delivery,stamp,count,Kind.SIGNED));
            events.add(new Input(delivery+random.nextInt(4000),stamp,count,Kind.SIGNED));
            events.sort(Comparator.comparingLong(Input::arrival));
            var r=new Reconcile(0);
            Gesture g=new Gesture(Gesture.Mode.FIRST_PRESS);
            if(random.nextBoolean())g=g.packet(frame(count,false),1000,1000).next();
            int actions=0;
            for(Input e:events){
                if(e.kind()==Kind.SIGNED){
                    var receipt=new Reconcile.Receipt(new UUID(0,trial),e.stamp(),e.arrival());
                    if(r.confirm(receipt)==Reconcile.Result.RECOVERED) {
                        actions++;
                        g=g.credit(e.stamp());
                    }
                } else {
                    boolean down=e.kind()==Kind.DOWN;
                    var d=g.packet(frame(e.count(),down),e.stamp(),e.arrival());
                    r.observeRelease(g.last,d.next().last);
                    g=d.next();
                    if(d.effect()==Gesture.Effect.TOGGLE && r.radio(e.stamp(),!down)==Reconcile.Result.RADIO) actions++;
                }
            }
            if(actions>1)extra+=actions-1;
            if(actions==0)lost++;
        }
        System.out.println("Isolated taps="+attempts+" extra="+extra+" lost="+lost);
        if(lost!=0 || extra!=0) throw new AssertionError();
    }
}
