package io.github.etiennebbeaulac.indexkey;
import java.util.*;

/** Two labeled taps after a long gap. All event times are artificial. */
final class PairGrid {
    enum Signal { DOWN, RELEASE, HOOK }
    enum Air { FULL, RELEASE_ONLY, MISSED }
    record Input(long arrival,Signal signal,int tap,long stamp) {}
    record Trial(int buttons,int repeats,int timely) {}
    static void add(List<Input> trace,int tap,long t,Air air,int delay) {
        if(air==Air.FULL)trace.add(new Input(t,Signal.DOWN,tap,t));
        if(air!=Air.MISSED)trace.add(new Input(t+190,Signal.RELEASE,tap,t+190));
        long coarse=(t+120)/1000*1000+2;
        trace.add(new Input(t+120+delay,Signal.HOOK,tap,coarse));
    }
    static Trial run(int start,int gap,Air a,Air b,int waitOne,int waitTwo) {
        var trace=new ArrayList<Input>();
        add(trace,0,start,a,waitOne);
        add(trace,1,start+gap,b,waitTwo);
        trace.sort(Comparator.comparingLong(Input::arrival));
        Gesture g=new Gesture(Gesture.Mode.FIRST_PRESS);
        g=g.packet(new byte[]{1,2,3,4,-1,0},100,100).next();
        Reconcile r=new Reconcile(10);
        boolean[] fired={false,false};
        int total=0,duplicates=0,timely=0;
        for(Input e:trace){
            boolean acted;
            if(e.signal()==Signal.HOOK){
                var receipt=new Reconcile.Receipt(new UUID(0,e.tap()),e.stamp(),e.arrival());
                acted=r.confirm(receipt)==Reconcile.Result.RECOVERED;
                if(acted) g=g.credit(receipt.release());
            }else{
                boolean press=e.signal()==Signal.DOWN;
                byte[] packet={1,2,3,4,(byte)(255+e.tap()+(press?0:1)),(byte)(press?32:0)};
                var d=g.packet(packet,e.stamp(),e.arrival());
                r.observeRelease(g.last,d.next().last);
                g=d.next();
                acted=d.effect()==Gesture.Effect.TOGGLE && r.radio(e.stamp(),!press)==Reconcile.Result.RADIO;
            }
            if(!acted) continue;
            if(fired[e.tap()])duplicates++;
            else {
                total++;
                if(e.arrival()<=start+gap*e.tap()+250)timely++;
            }
            fired[e.tap()]=true;
        }
        return new Trial(total,duplicates,timely);
    }
    public static void main(String[] args) {
        for(int gap:new int[]{1000,1250,1500,2000,3000,5000,10000}) {
            int complete=0,repeats=0,fast=0,pairs=0,available=0,ordered=0,both=0;
            for(int ms=0;ms<1000;ms+=50)
            for(Air a:Air.values())for(Air b:Air.values())
            for(int d:new int[]{600,1000,1700,3200,5900})for(int e:new int[]{600,1000,1700,3200,5900}) {
                var s=run(360000+ms,gap,a,b,d,e);
                if(s.buttons()==2 && s.repeats()==0)complete++;
                if(a!=Air.MISSED || 120+d<gap) {
                    ordered++;
                    if(s.buttons()==2 && s.repeats()==0) both++;
                }
                repeats+=s.repeats();
                fast+=s.timely();
                if(a!=Air.MISSED)available++;
                if(b!=Air.MISSED)available++;
                pairs++;
            }
            if(repeats!=0) throw new AssertionError("Repeat at gap "+gap);
            if(gap>=2000 && complete<pairs*9/10) throw new AssertionError("Missing pairs at gap "+gap);
            System.out.printf("gap=%d complete=%d/%d extra=%d within250=%d/%d firstBeforeSecond=%d/%d%n",gap,complete,pairs,repeats,fast,available,both,ordered);
        }
    }
}
