package mcbot.agent.memory;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;
import mcbot.agent.memory.domain.MemoryImpression;

/** Player wall-clock parsing and impression observed-at clock domains for recall scoring. */
final class RecallTimeSemantics {
    static final String CLOCK_SERVER_TICK = "server_tick";
    static final String CLOCK_EPOCH_MS = "epoch_ms";

    /**
     * Returned when {@code recordedAt} is missing or not ISO-8601 / epoch milliseconds. Prevents silent
     * {@link System#currentTimeMillis()} and false age decay.
     */
    static final long UNRESOLVED_NOW_MILLIS = -1L;

    private RecallTimeSemantics() {}

    static long parsePlayerRecordedAt(String recordedAt) {
        if (recordedAt == null || recordedAt.isBlank()) {
            return UNRESOLVED_NOW_MILLIS;
        }
        String trimmed = recordedAt.trim();
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException ignored) {
            try {
                return Instant.parse(trimmed).toEpochMilli();
            } catch (DateTimeParseException ignored2) {
                return UNRESOLVED_NOW_MILLIS;
            }
        }
    }

    static boolean mayApplyAgeDecay(MemoryImpression impression, long nowMillis) {
        if (!isPositiveEpochMillis(nowMillis)) {
            return false;
        }
        if (observedClock(impression) != ObservedClock.EPOCH_MS) {
            return false;
        }
        Long observed = impression == null ? null : impression.getObservedAt();
        if (!isPositiveEpochMillis(observed)) {
            return false;
        }
        if (observed > nowMillis) {
            return false;
        }
        return true;
    }

    static boolean isUsableNowMillis(long nowMillis) {
        return isPositiveEpochMillis(nowMillis);
    }

    private static boolean isPositiveEpochMillis(Long millis) {
        return millis != null && millis > 0L;
    }

    private enum ObservedClock {
        EPOCH_MS,
        SERVER_TICK,
        UNKNOWN
    }

    private static ObservedClock observedClock(MemoryImpression impression) {
        if (impression == null) {
            return ObservedClock.UNKNOWN;
        }
        Map<String, String> structured = impression.getStructured();
        if (structured == null || structured.isEmpty()) {
            return ObservedClock.UNKNOWN;
        }
        String clock = structured.get("clock");
        if (clock == null || clock.isBlank()) {
            return ObservedClock.UNKNOWN;
        }
        if (CLOCK_SERVER_TICK.equals(clock)) {
            return ObservedClock.SERVER_TICK;
        }
        if (CLOCK_EPOCH_MS.equals(clock)) {
            return ObservedClock.EPOCH_MS;
        }
        return ObservedClock.UNKNOWN;
    }
}