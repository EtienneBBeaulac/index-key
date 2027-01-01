package io.github.etiennebbeaulac.indexkey;
import java.nio.file.*;
import java.util.*;

final class Replay {
    static List<String> run(String file,Gesture.Mode mode) throws Exception {
        Gesture g=new Gesture(mode);
        List<String> actions=new ArrayList<>();
        for(String row:Files.readAllLines(Path.of(file))){
            String[] fields=row.split("\\s+");
            long t=Long.parseLong(fields[0]);
            int n=Integer.parseInt(fields[1]),flags=Integer.parseInt(fields[2]);
            if(g.due()<=t) {
                Gesture.Decision tick=g.tick(g.due());
                g=tick.next();
                record(g,tick.effect(),actions);
            }
            Gesture.Decision step=g.packet(new byte[]{0,1,2,3,(byte)n,(byte)flags},t,t);
            g=step.next();
            record(g,step.effect(),actions);
        }
        if(g.due()!=Long.MAX_VALUE) record(g,g.tick(g.due()).effect(),actions);
        return actions;
    }
    static void record(Gesture g,Gesture.Effect effect,List<String> actions) {
        if(effect==Gesture.Effect.NONE) return;
        int index=g.last.down()?g.last.count():((g.last.count()-1)&255);
        actions.add(index+(g.last.down()?"+":"-"));
    }
    public static void main(String[] args) throws Exception {
        for(String file:args) {
            var shorties=run(file,Gesture.Mode.SHORT_ONLY);
            var fast=run(file,Gesture.Mode.FIRST_PRESS);
            if(file.endsWith("paired.tsv") && (!shorties.isEmpty() || !fast.isEmpty()))
                throw new AssertionError("Idle packets triggered playback");
            System.out.println(Path.of(file).getFileName()+"  short="+shorties+" first="+fast);
        }
    }
}
