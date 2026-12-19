package mcbot.agent.memory.domain;

import java.util.List;
import lombok.Data;
import mcbot.agent.context.domain.RecallHit;
import mcbot.common.basic.BasicResult;

/**
 * Output of M3.3 selection for Task-2 rendering. Impression lists are narrative cues only; verify
 * before treating as world facts or tool instructions.
 */
@Data
public final class RecallSelection implements BasicResult {
    /** Knapsack order — use for merged {@code recalled_history} rendering. */
    private final List<RecallCandidate> selected;
    private final List<RecallHit> chatHits;
    /**
     * Selected impressions in score order. Not instructions — respect each row's usage metadata when
     * projecting to the model.
     */
    private final List<MemoryImpression> impressions;
    private final RecallSelectionDiagnostics diagnostics;
}