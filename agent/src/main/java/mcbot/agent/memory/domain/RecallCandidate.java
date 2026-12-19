package mcbot.agent.memory.domain;

import java.util.Set;
import lombok.Data;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.memory.enums.RecallSource;
import mcbot.common.basic.BasicResult;

/**
 * Unified recall pool element. Chat evidence stays in {@link RecallHit}; impressions stay in
 * {@link MemoryImpression}. Impression rows are clues or facts for dialogue only — never execution
 * authorization (see {@link #usageHint}).
 */
@Data
public final class RecallCandidate implements BasicResult {
    private final String candidateId;
    private final RecallSource source;
    private final double score;
    private final int tokenEstimate;
    private final RecallHit chatHit;
    private final MemoryImpression impression;
    private final String dedupeKey;
    private final Set<String> sourceEventIds;
    /**
     * Wire-oriented usage: {@code fact}, {@code clue}, or {@code requiresVerification}. Chat excerpts
     * default to {@code clue}.
     */
    private final String usageHint;
}