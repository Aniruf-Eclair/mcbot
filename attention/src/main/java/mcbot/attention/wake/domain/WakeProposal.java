package mcbot.attention.wake.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import mcbot.attention.wake.enums.WakePriority;
import mcbot.common.basic.BasicResult;

/** Bounded proposal produced by attention; carries references only, never world handles or prompt text. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WakeProposal implements BasicResult {
    private long proposalId;
    private String sourceId;
    private String subject;
    private String taskId;
    private String reason;
    private String eventId;
    private String evidence;
    private String dimensionKey;
    private WakePriority priority;
    private long createdAtTick;
    private long updatedAtTick;
    private long expiresTick;
    private int mergedCount;
    private long bindingGeneration;
}
