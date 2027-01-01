package io.github.etiennebbeaulac.indexkey;
import static io.github.etiennebbeaulac.indexkey.SyncWindow.*;

final class SyncCheck {
    static int checks;
    static void require(boolean condition) {
        if(!condition)throw new AssertionError("Check "+checks);
        checks++;
    }
    static Gesture.Reading read(int n,boolean down,long t) {
        return new Gesture.Reading(n&255,down,t,1);
    }
    public static void main(String[] args) {
        for(int start=0;start<256;start++) {
            SyncWindow state=new Idle();
            for(int i=0;i<6;i++) {
                long t=10000+1000L*i;
                int n=start+i;
                if(i%2==1) {
                    state=state.observe(read(n,true,t),t+1);
                    require(state instanceof Recording);
                }
                state=state.observe(read(n+1,false,t+110),t+120);
                require(state instanceof Waiting w && w.deadline()==t+110+QUIET_MS);
                require(state.observe(read(n+1,false,t+540),t+550)==state);
                require(SyncWindow.due((Waiting)state,t+1000)==Due.WAIT);
            }
            Waiting w=(Waiting)state;
            require(SyncWindow.due(w,w.deadline())==Due.CONNECT);
            require(SyncWindow.due(w,w.deadline()+MAX_LATE_MS+1)==Due.EXPIRED);
            state=new Finished(w.count());
            require(state.observe(read(start+6,false,55000),55030)==state);
            require(state.observe(read(start+7,false,56000),56050) instanceof Waiting);
            require(state.observe(read(start+7,false,56000),57000) instanceof Finished);
            require(w.observe(read(start+6,true,16500),16500) instanceof Recording);
        }
        System.out.println("Quiet window checks passed "+checks);
    }
}
