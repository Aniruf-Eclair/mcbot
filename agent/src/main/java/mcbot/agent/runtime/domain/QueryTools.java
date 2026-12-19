package mcbot.agent.runtime.domain;

import lombok.Data;
import mcbot.agent.runtime.port.QueryLocalTools;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.common.basic.BasicResult;

/** A request's directory and executor bound to that exact directory and policy. */
@Data
public final class QueryTools implements BasicResult {
    private final ToolSelection selection;
    private final QueryToolExecutor executor;
    private transient QueryLocalTools localTools;
}
