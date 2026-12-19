package mcbot.agent.integration.mcp;

import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import mcbot.McpToolContributions;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.console.mcp.ConsoleCommandMcpController;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;

/** Only the in-process catalog receives workspace targets and the companion command callback. */
@RequiredArgsConstructor
public final class AgentToolSource {
    private final McpToolDispatcher.Session session;
    private final Function<Class<?>, Object> worldTools;
    private final Function<ConsoleCommandParam, ConsoleCommandResult> companion;

    public McpToolDispatcher open(Function<Class<?>, Object> workspaceTools) {
        var loader = getClass().getClassLoader();
        var commands = companion == null ? null : new ConsoleCommandMcpController(companion);
        var registry = McpToolContributions.load(loader).worldRegistry(type -> {
            if (type == ConsoleCommandMcpController.class) {
                return commands;
            }
            var target = workspaceTools.apply(type);
            return target != null ? target : worldTools.apply(type);
        }, (entry, args) -> entry.invoke(args, ModJson.toMap(args)), ignored -> null);
        return new McpToolDispatcher(registry, session);
    }
}
