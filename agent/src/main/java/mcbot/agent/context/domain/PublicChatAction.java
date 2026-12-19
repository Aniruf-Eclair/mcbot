package mcbot.agent.context.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import mcbot.agent.tool.domain.MovementFacts;
import mcbot.common.basic.BasicResult;

/** Save format. The sequence pairs each requested action with its own outcome and validated facts. */
@Data
@AllArgsConstructor
public final class PublicChatAction implements BasicResult {
    private final Integer sequence;
    private final String tool;
    private final String status;
    private final String issue;
    private final MovementFacts movement;

    public PublicChatAction(Integer sequence, String tool, String status,
            String issue) {
        this(sequence, tool, status, issue, null);
    }
}
