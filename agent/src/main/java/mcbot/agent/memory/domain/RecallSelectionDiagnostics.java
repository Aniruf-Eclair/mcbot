package mcbot.agent.memory.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Counters for recall injection diagnostics (M3.5). */
@Data
public final class RecallSelectionDiagnostics implements BasicResult {
    private final int candidatesCollected;
    private final int droppedContextOverlap;
    private final int droppedDedup;
    private final int selectedCount;
    private final int selectedChat;
    private final int selectedImpression;
    private final int selectedTokens;
}