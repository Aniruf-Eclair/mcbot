package mcbot.agent.runtime.port;

import java.util.List;
import java.util.function.Function;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.mcp.catalog.domain.ToolDefinition;

/** Model-only tools bound to this question. Only the supplied callback can create action evidence. */
public interface QueryLocalTools {
    List<ToolDefinition> definitions();

    /** Zero for a reader, or the maximum number of action receipts to reserve before execution. */
    int maxActions(String name);

    ToolExecutionResult execute(ToolCall call,
            String playerText, Function<ToolCall, ToolExecutionResult> invoke);

    /** Keep local inputs and structured replies out of player-facing speech. */
    boolean containsPayload(String speech);

    default boolean handles(ToolCall call) {
        return call != null && definitions().stream().anyMatch(tool -> tool.getName().equals(call.getName()));
    }
}
