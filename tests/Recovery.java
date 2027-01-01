package io.github.etiennebbeaulac.indexkey;

import java.nio.file.*;
import java.util.*;
import static io.github.etiennebbeaulac.indexkey.Reconcile.Result.*;

final class Recovery {
    static int checks;
    static void expect(Object actual,Object expected) {
        checks++;
        if(!expected.equals(actual))throw new AssertionError(actual+" expected "+expected);
    }
    static Reconcile.Receipt receipt(int id,long t,long now) {
        return new Reconcile.Receipt(new UUID(0,id),t,now);
    }
    static void replay(String path,int expectedRadio,Set<Integer> missing,List<String> expected) throws Exception {
        var live=new Reconcile(0);
        var gesture=new Gesture(Gesture.Mode.FIRST_PRESS);
        var sequence=new ArrayList<String>();
        int original=0;
        for(String row:Files.readAllLines(Path.of(path))) {
            String[] fields=row.split("\t");
            long now=Long.parseLong(fields[1]);
            int n=Integer.parseInt(fields[2]);
            if(fields[0].equals("radio")){
                long t=now-Integer.parseInt(fields[5]);
                var d=gesture.packet(new byte[]{0,0,0,Byte.parseByte(fields[4]),(byte)n,Byte.parseByte(fields[3])},t,now);
                live.observeRelease(gesture.last,d.next().last);
                gesture=d.next();
                if(d.effect()==Gesture.Effect.TOGGLE) {
                    original++;
                    if(live.radio(t,!gesture.last.down())==RADIO)sequence.add("radio"+n);
                }
            } else {
                int id=Integer.parseInt(fields[3]);
                var e=receipt(id,n,now);
                var decision=live.confirm(e);
                expect(decision,missing.contains(id)?RECOVERED:MATCHED);
                if(decision==RECOVERED) {
                    gesture=gesture.credit(e.release());
                    sequence.add("recovered"+id);
                }
                expect(live.confirm(e),DUPLICATE);
            }
        }
        expect(original,expectedRadio);
        expect(sequence,expected);
        System.out.println(path+" "+sequence);
    }
    public static void main(String[] args) throws Exception {
        replay("tests/ring-resume.tsv",4,Set.of(92),
            List.of("radio89","radio90","radio91","recovered92","radio93"));
        replay("tests/ring-pairs.tsv",2,Set.of(95,96),
            List.of("radio94","recovered95","recovered96","radio97"));
        replay("tests/ring-connected.tsv",1,Set.of(),List.of("radio98"));
        replay("tests/ring-hid.tsv",2,Set.of(),List.of("radio104","radio106"));
        replay("tests/ring-direct.tsv",6,Set.of(),List.of("radio111","radio112","radio114","radio115","radio116","radio117"));
        var test=new Reconcile(100);
        expect(test.confirm(receipt(1,10,500)),EXPIRED);
        expect(test.confirm(receipt(2,1000,10001)),EXPIRED);
        expect(test.confirm(receipt(3,20000,10002)),EXPIRED);
        expect(test.radio(11000,false),RADIO);
        expect(test.confirm(receipt(4,10900,15000)),MATCHED);
        expect(test.confirm(receipt(5,13000,15600)),RECOVERED);
        expect(test.confirm(receipt(5,14900,15800)),DUPLICATE);
        expect(test.radio(15900,true),DUPLICATE);
        expect(test.radio(17000,false),RADIO);
        expect(test.confirm(receipt(6,14000,17500)),SUPERSEDED);
        expect(test.confirm(receipt(7,21000,21030)),MATCHED);
        expect(test.confirm(receipt(8,22500,23100)),RECOVERED);
        expect(test.confirm(receipt(9,22500,24200)),DUPLICATE);
        expect(test.confirm(receipt(8,22500,39500)),EXPIRED);
        var two=new Reconcile(100);
        expect(two.confirm(receipt(1,1000,3210)),RECOVERED);
        expect(two.confirm(receipt(2,3000,3390)),RECOVERED);
        expect(two.confirm(receipt(3,2000,3430)),SUPERSEDED);
        expect(two.radio(3550,false),RADIO);
        expect(two.confirm(receipt(4,3500,4120)),MATCHED);
        expect(two.confirm(receipt(5,4300,4980)),RECOVERED);
        var coarse=new Reconcile(0);
        expect(coarse.radio(5190,false),RADIO);
        expect(coarse.confirm(receipt(10,5000,6080)),MATCHED);
        expect(coarse.confirm(receipt(11,6002,7180)),RECOVERED);
        for(int initial=0;initial<256;initial++) {
            Gesture g=new Gesture(Gesture.Mode.FIRST_PRESS);
            g=g.packet(new byte[]{1,2,3,4,(byte)initial,0},10,10).next();
            g=g.credit(1000).credit(2000);
            for(int i=0;i<3;i++) {
                long time=4050+i*900;
                var d=g.packet(new byte[]{1,2,3,4,(byte)(initial+i),0},time,time);
                expect(d.effect(),Gesture.Effect.NONE);
                g=d.next();
            }
            expect(g.packet(new byte[]{1,2,3,4,(byte)(initial+3),0},20000,20000).effect(),Gesture.Effect.TOGGLE);
        }
        System.out.println(checks+" reconciliation checks passed");
    }
}
