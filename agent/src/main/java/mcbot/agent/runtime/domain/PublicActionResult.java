package mcbot.agent.runtime.domain;

import lombok.Data;
import mcbot.agent.runtime.enums.PublicActionStatus;
import mcbot.agent.tool.domain.MovementFacts;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.common.basic.BasicResult;

/** One query-local receipt. No provider IDs, arguments, output, source or exception text. */
@Data
public final class PublicActionResult implements BasicResult {
    private final Integer sequence;
    private final String tool;
    private final PublicActionStatus status;
    private final PublicToolIssue issue;
    private final MovementFacts movement;
}
