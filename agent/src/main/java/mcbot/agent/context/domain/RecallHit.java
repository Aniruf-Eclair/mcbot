package mcbot.agent.context.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Ranked evidence. A missing item means that only the recorded action outcome matched. */
@Data
public final class RecallHit implements BasicResult {
    private final String archiveId;
    private final PublicChatTurn turn;
    private final SegmentSummary.Item item;
    private final String summary;
}
