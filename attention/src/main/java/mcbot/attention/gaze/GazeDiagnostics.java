package mcbot.attention.gaze;

import java.util.Arrays;
import lombok.extern.slf4j.Slf4j;
import mcbot.attention.gaze.enums.IdleGazeCoverage;

@Slf4j
final class GazeDiagnostics {
    private static final int REPORT_TICKS = 200;
    private final int[] elapsed = new int[32]; // Power-of-two nanosecond buckets.
    private int invocations;
    private int rows;
    private int peakRows;
    private int skipped;
    private int limited;
    private long nextReport = -1;

    long start() {
        return log.isDebugEnabled() ? System.nanoTime() : 0;
    }

    void finish(long start) {
        if (start == 0) return;
        long nanos = Math.max(1, System.nanoTime() - start);
        elapsed[Math.min(elapsed.length - 1, 64 - Long.numberOfLeadingZeros(nanos))]++;
        invocations++;
    }

    void coverage(IdleGazeCoverage coverage, boolean truncated) {
        if (!log.isDebugEnabled()) return;
        if (coverage == IdleGazeCoverage.SKIPPED) skipped++;
        if (coverage == IdleGazeCoverage.PARTIAL || truncated) limited++;
    }

    void published(long tick, int count) {
        if (!log.isDebugEnabled()) return;
        if (nextReport < 0) nextReport = tick + REPORT_TICKS;
        rows += count;
        peakRows = Math.max(peakRows, count);
    }

    void report(long tick) {
        if (!log.isDebugEnabled()) return;
        if (nextReport < 0) nextReport = tick + REPORT_TICKS;
        if (tick < nextReport) return;
        log.debug("idle_gaze event=attention_budget tick={} samples={} max_per_publication={} skipped_sources={} "
                + "limited_sources={} call_p99_ns_upper={}", tick, rows, peakRows, skipped, limited, p99());
        reset();
        nextReport = tick + REPORT_TICKS;
    }

    private long p99() {
        int remaining = (int) Math.ceil(invocations * 0.99);
        for (int bucket = 0; bucket < elapsed.length; bucket++) {
            remaining -= elapsed[bucket];
            if (remaining <= 0) return 1L << bucket;
        }
        return 1L << (elapsed.length - 1);
    }

    void reset() {
        Arrays.fill(elapsed, 0);
        invocations = rows = peakRows = skipped = limited = 0;
        nextReport = -1;
    }
}
