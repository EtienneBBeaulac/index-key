package io.github.etiennebbeaulac.indexkey;

import java.util.*;
import static io.github.etiennebbeaulac.indexkey.Gesture.*;

/** Six single taps without webhooks, starting with a known count. */
final class Cadence {
    enum Coverage { BOTH, DOWN, RELEASE }
    record Step(long ms,int count,boolean down) {
        byte[] packet() { return new byte[]{1,2,3,4,(byte)count,(byte)(down?96:64)}; }
    }
    static int burst(Random random,int gap) {
        int count=random.nextInt(256);
        var g=new Gesture(Mode.FIRST_PRESS);
        g=g.packet(new Step(100,count,false).packet(),100,100).next();
        int missing=0;
        for(int i=0;i<6;i++) {
            long press=360000L+(long)gap*i;
            long release=press+55+random.nextInt(145);
            Coverage coverage=Coverage.values()[random.nextInt(3)];
            List<Step> steps=new ArrayList<>();
            if(coverage!=Coverage.RELEASE) steps.add(new Step(press+random.nextInt(45),count,true));
            count=(count+1)&255;
            if(coverage!=Coverage.DOWN) {
                long first=release+random.nextInt(201);
                steps.add(new Step(first,count,false));
                steps.add(new Step(first+30,count,false));
                steps.add(new Step(first+210,count,false));
            }
            int fired=0;
            for(Step s:steps) {
                Decision d=g.packet(s.packet(),s.ms(),s.ms()+random.nextInt(15));
                g=d.next();
                if(d.effect()==Effect.TOGGLE)fired++;
            }
            if(fired>1)throw new AssertionError("Duplicate at "+i);
            if(fired==0)missing++;
        }
        return missing;
    }
    public static void main(String[] args) {
        for(int gap:new int[]{900,1000,1100,1250}) {
            var random=new Random(918740);
            int n=10000,clean=0,missing=0;
            for(int i=0;i<n;i++){
                int m=burst(random,gap);
                if(m==0)clean++;
                missing+=m;
            }
            if(gap>=1000 && missing!=0)throw new AssertionError("Lost steps at "+gap);
            System.out.printf("Radio only %dms fullRuns=%d/%d accepted=%d/%d%n",gap,clean,n,6*n-missing,6*n);
        }
    }
}
