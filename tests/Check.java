package io.github.etiennebbeaulac.indexkey;
import java.util.*;
import java.nio.file.*;

final class Check {
    static class Playback {
        Gesture g;
        List<Long> times=new ArrayList<>();
        Playback(Gesture.Mode mode) {g=new Gesture(mode);}
        void step(Gesture.Decision d, long time) { g=d.next(); if(d.effect()==Gesture.Effect.TOGGLE) times.add(time); }
        void receive(long t,int n,int flags) {
            if(g.due()<=t) step(g.tick(g.due()),g.due());
            step(g.packet(new byte[]{1,2,3,4,(byte)n,(byte)flags},t,t),t);
        }
        void flush() { if(g.due()!=Long.MAX_VALUE) step(g.tick(g.due()),g.due()); }
    }
    static int checks=0;
    static void check(boolean pass,String name) {
        if (!pass) throw new AssertionError(name);
        checks++;
    }
    static void scenario(String label,int shortCount,int firstCount,int... values) {
        for (Gesture.Mode mode:Gesture.Mode.values()) {
            Playback p=new Playback(mode);
            for(int i=0;i<values.length;i+=3) p.receive(values[i],values[i+1],values[i+2]);
            p.flush();
            check(p.times.size()==(mode==Gesture.Mode.SHORT_ONLY?shortCount:firstCount),label+" "+mode+" "+p.times);
        }
    }
    public static void main(String[] args) throws Exception {
        scenario("single",1,1, 0,13,32, 100,14,0);
        scenario("duplicates and wrap",1,1, 0,255,96, 70,255,32, 90,0,64, 100,0,0, 1400,0,0);
        scenario("double",0,1, 0,10,32, 80,11,0, 160,11,32, 280,12,0);
        scenario("triple",0,1, 0,10,32, 80,11,0, 160,11,32, 280,12,0, 350,12,32, 480,13,0);
        scenario("merged",0,1, 0,10,32, 275,12,0);
        scenario("hold",0,1, 0,1,32, 600,1,32, 1400,1,32, 2400,2,0);
        scenario("voice after click",0,1, 0,1,32, 100,2,0, 240,2,32, 2100,3,0);
        scenario("idle baseline",0,0, 10,141,0, 75,141,64, 800,141,0, 9000,141,0);
        scenario("missing down",0,1, 0,47,0, 5000,48,0, 5120,48,0);
        scenario("missing release",0,1, 0,5,0, 100,5,32, 120,5,32);
        scenario("missed releases",0,3, 0,5,32, 2100,6,32, 5100,7,32);
        scenario("delayed release",0,1, 0,5,32, 2500,6,0, 5200,6,0);
        scenario("separated",2,2, 0,1,32, 100,2,0, 1500,2,32, 1580,3,0);
        scenario("release after silence",0,1, 0,42,0, 50000,43,0);
        scenario("refreshed baseline",0,1, 0,42,0, 24000,42,0, 47500,42,0, 50000,43,0);
        scenario("hold duration from first report",0,1, 0,42,32, 2000,42,32, 2050,43,0);
        scenario("idle does not extend cooldown",2,2, 0,2,32, 100,3,0, 1200,3,0, 1210,3,32, 1350,4,0);
        scenario("release at 30s",0,1, 0,42,0, 30000,43,0);
        scenario("counter reset",0,0, 0,42,0, 2000,0,0);
        scenario("out of order",1,1, 0,14,32, 100,15,0, 90,14,32, 300,15,0);
        scenario("first unpressed packet",0,0, 720000,44,64, 721000,44,0);
        scenario("six minutes idle",0,1, 0,85,64, 360000,86,64, 361000,86,0);
        scenario("overnight wrap",0,1, 0,255,0, 28800000,0,64);
        scenario("missed release then missed press",0,2, 0,84,32, 360000,86,0);
        scenario("late release following press",0,1, 0,84,32, 360000,85,64);
        scenario("delayed press echo",0,1, 0,84,32, 1500,84,0, 2000,85,0);
        scenario("late prior counter",0,1, 0,84,0, 35000,85,0, 40000,84,0, 90000,85,0);
        scenario("new press after idle jump",0,1, 0,84,0, 35000,87,0, 85000,88,0);
        scenario("no change despite service flags",0,0, 0,85,64, 370000,85,0, 750000,85,192);
        scenario("inferred release then multiple",0,1, 0,10,0, 60000,11,0, 60090,11,32, 60190,12,0);
        scenario("ignored group owns release",0,1, 0,10,32, 120,11,32, 90000,12,64);
        scenario("wrap from missed hold end",0,2, 0,255,32, 1200000,1,0);
        scenario("rolling hold",0,1, 0,10,32, 1080,10,32, 1220,11,32, 2300,11,32, 2390,12,32, 2430,13,0);
        scenario("late first release",0,2, 0,14,0, 1380,15,64, 2000,15,96);
        scenario("two orphan releases",0,2, 0,254,0, 1380,255,64, 2000,0,64);
        scenario("tight double",0,1, 0,29,32, 70,30,0, 440,30,32, 480,31,0);
        scenario("blocked group stays blocked",0,1, 0,29,32, 240,30,32, 900,31,32);
        for(int n=0;n<256;n++) {
            var prior=OptionalInt.of(n);
            var g=new Gesture(Gesture.Mode.FIRST_PRESS);
            for(int step:new int[]{-1,0,1,2,9}) {
                byte[] p={0,1,2,3,(byte)(n+step),64};
                var d=g.packet(p,150,150,prior);
                check((d.effect()==Gesture.Effect.TOGGLE)==(step==1),"restart delta "+step);
                check(d.next().packet(p,200,201).effect()==Gesture.Effect.NONE,"restart duplicate");
            }
            byte[] down={0,1,2,3,(byte)n,96};
            check(g.packet(down,300,300,prior).effect()==Gesture.Effect.TOGGLE,"fresh down after restart");
            check(g.packet(down,300,300,OptionalInt.of((n+1)&255)).effect()==Gesture.Effect.NONE,"already counted down");
            check(g.packet(down,300,1500,prior).effect()==Gesture.Effect.NONE,"stale restart");
        }
        Playback changed=new Playback(Gesture.Mode.FIRST_PRESS);
        changed.receive(0,42,0);
        changed.step(changed.g.packet(new byte[]{9,2,3,4,43,0},60000,60000),60000);
        check(changed.times.isEmpty(),"new fingerprint seeds only");
        Playback slow=new Playback(Gesture.Mode.FIRST_PRESS);
        slow.receive(10,85,0);
        slow.step(slow.g.packet(new byte[]{1,2,3,4,86,64},60000,60800),60800);
        slow.receive(61200,86,64);
        slow.receive(62000,87,64);
        check(slow.times.equals(List.of(62000L)),"queued packet cannot play later");
        Playback stale=new Playback(Gesture.Mode.FIRST_PRESS);
        stale.receive(0,42,0);
        stale.receive(35000,42,0);
        stale.receive(20000,43,0);
        check(stale.times.isEmpty(),"duplicate advances ordering watermark");
        for (Gesture.Mode m:Gesture.Mode.values()) {
            Playback p=new Playback(m);
            p.step(p.g.packet(null,0,0),0);
            p.step(p.g.packet(new byte[3],0,0),0);
            p.step(p.g.packet(new byte[]{0,0,0,0,5,32},1,2001),2001);
            p.receive(2100,6,0); p.flush();
            check(p.times.isEmpty(),"corrupt and delayed "+m);
        }
        for(int before=0;before<=255;before++) {
            Playback idle=new Playback(Gesture.Mode.FIRST_PRESS);
            idle.receive(0,before,64);
            idle.receive(360000,before,0);
            idle.receive(720000,(before+1)&255,64);
            idle.receive(720001,(before+1)&255,64);
            idle.receive(721000,(before+1)&255,0);
            check(idle.times.equals(List.of(720000L)),"idle rollover "+before);
        }
        for(String arg:args) {
            List<String> rows=Files.readAllLines(Path.of(arg));
            String name=Path.of(arg).getFileName().toString();
            if (name.equals("usb-receipt-signed-v2-device.tsv")) {
                Playback partial=new Playback(Gesture.Mode.FIRST_PRESS);
                int lost=0;
                for (String row:rows) {
                    String[] values=row.split("\t");
                    long t=Long.parseLong(values[0]);
                    if(t==709740) { lost++; continue; }
                    partial.receive(t,Integer.parseInt(values[1]),Integer.parseInt(values[2]));
                }
                check(lost==1 && partial.times.equals(List.of(8210L,709950L,725980L,796930L)),
                    "replay with one missing press across 692 seconds of silence");
            }
            System.out.print(name+" ("+rows.size()+")");
            for(Gesture.Mode mode:Gesture.Mode.values()) {
                Playback p=new Playback(mode);
                for(String row:rows) {
                    String[] values=row.split("\\s+");
                    p.receive(Long.parseLong(values[0]),Integer.parseInt(values[1]),Integer.parseInt(values[2]));
                }
                p.flush();
                System.out.print(" "+mode+" "+p.times);
            }
            System.out.println();
        }
        System.out.println(checks+" assertions passed");
    }
}
