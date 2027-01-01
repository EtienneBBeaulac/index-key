package io.github.etiennebbeaulac.indexkey;

import java.util.List;
import java.util.stream.Stream;

/** Android can silently drop the sixth scan registration in a rolling 30-second window. */
record ScanBudget(List<Long> starts) {
    private static final int LIMIT=5;
    private static final long WINDOW_MS=31_000;
    ScanBudget { starts=List.copyOf(starts); }
    sealed interface Decision permits Delay, Start {}
    record Delay(long millis) implements Decision {}
    record Start(ScanBudget next) implements Decision {}
    Decision attempt(long now) {
        var recent=starts.stream().filter(t->t<=now && now-t<WINDOW_MS).sorted().toList();
        if(recent.size()>=LIMIT) return new Delay(recent.get(0)+WINDOW_MS-now);
        return new Start(new ScanBudget(Stream.concat(recent.stream(),Stream.of(now)).toList()));
    }
}
