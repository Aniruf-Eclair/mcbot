package mcbot.attention.wake.enums;

/**
 * Closed outcome of signal intake.
 *
 * <ul>
 *   <li>{@link #ACCEPTED} — a new independent active proposal was created.</li>
 *   <li>{@link #MERGED} — the signal matched an active proposal (same source+eventId, or derived
 *       source+subject+taskId when eventId is blank); the proposal was updated and {@code mergedCount} grew.</li>
 *   <li>{@link #SUPPRESSED_COOLDOWN} — a new independent event arrived inside the source cooldown window.</li>
 *   <li>{@link #REJECTED_UNKNOWN_SOURCE} — sourceId is not declared by any scanned {@code @Wake} method.</li>
 *   <li>{@link #REJECTED_INVALID} — null/malformed signal, blank sourceId, negative tick, future tick, or a
 *       closed sink.</li>
 *   <li>{@link #REJECTED_SCOPE} — no bound scope, or dimensionKey / non-zero bindingGeneration does not match
 *       the current scope.</li>
 *   <li>{@link #REJECTED_STALE} — already expired at the current tick, an old tick relative to the state
 *       clock, or a queued signal captured under a previous scope epoch.</li>
 *   <li>{@link #DROPPED_QUEUE_FULL} — runtime queue was full when {@code emit} was called; the caller was not
 *       blocked.</li>
 *   <li>{@link #DROPPED_PROPOSAL_LIMIT} — active proposal capacity was reached; the new independent candidate
 *       was dropped while existing candidates remained mergable.</li>
 *   <li>{@link #REJECTED_CLOSED} — emitted to a closed runtime.</li>
 * </ul>
 */
public enum WakeDecision {
    ACCEPTED,
    MERGED,
    SUPPRESSED_COOLDOWN,
    REJECTED_UNKNOWN_SOURCE,
    REJECTED_INVALID,
    REJECTED_SCOPE,
    REJECTED_STALE,
    DROPPED_QUEUE_FULL,
    DROPPED_PROPOSAL_LIMIT,
    REJECTED_CLOSED
}
