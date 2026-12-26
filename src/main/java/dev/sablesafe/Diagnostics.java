package dev.sablesafe;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

final class Diagnostics {
    private static final System.Logger LOG = System.getLogger("SableSafeNBT");
    private static final Set<String> MAPPERS = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<String, Long> TIMES = new ConcurrentHashMap<>();
    private Diagnostics() {}

    static void unknownMapper(String name) {
        if (MAPPERS.add(name)) LOG.log(System.Logger.Level.WARNING,
                "No extra NBT fields granted to mapper {0}; some links may reset.", name);
    }

    static Rejection reason(String stage, Throwable e, Rejection fallback) {
        if (e instanceof Rejection.Failure denied) return denied.reason;
        String key = stage + ":" + e.getClass().getName();
        long now = System.nanoTime();
        Long last = TIMES.putIfAbsent(key, now);
        if (last == null || (now - last >= TimeUnit.MINUTES.toNanos(1) && TIMES.replace(key, last, now))) {
            StringBuilder report = new StringBuilder("Unexpected blueprint error at ").append(stage);
            // A third-party exception message may contain a complete player-provided tag.
            for (int i = 0; e != null && i < 4; i++, e = e.getCause()) {
                report.append("\n").append(e.getClass().getName());
                var frames = e.getStackTrace();
                for (int f = 0; f < Math.min(12, frames.length); f++) report.append("\n  at ").append(frames[f]);
            }
            LOG.log(System.Logger.Level.WARNING, report.toString());
        }
        return fallback;
    }
}
