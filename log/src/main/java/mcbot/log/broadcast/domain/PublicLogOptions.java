package mcbot.log.broadcast.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Immutable world snapshot. The agent notice switch is independent of the MCP filters. */
@Data
public final class PublicLogOptions implements BasicResult {
    private final boolean enabled;
    private final boolean errorsOnly;
    private final boolean toolCalls;
    private final boolean agentErrors;
}
