package mcbot.platform.console;

import java.util.function.Function;
import mcbot.McpToolContributions;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.console.mcp.ConsoleCommandMcpController;
import mcbot.platform.console.mcp.ConsoleMessageMcpController;

/** MCP registry tool/service resolution for console — no HTTP or {@code BodyMcp}. */
public final class ConsoleMcpWiring {
    private ConsoleMcpWiring() {}

    public static Object resolveTool(Class<?> type, ConsoleCommands consoleCommands) {
        return resolveTool(type, consoleCommands, ignored -> null);
    }

    public static Object resolveTool(Class<?> type, ConsoleCommands consoleCommands,
                                     Function<Class<?>, Object> worldTools) {
        if (type == ConsoleCommandMcpController.class)
            return consoleCommands == null ? null : new ConsoleCommandMcpController(consoleCommands::run);
        if (type == ConsoleMessageMcpController.class)
            return consoleCommands == null ? null : new ConsoleMessageMcpController(consoleCommands);
        return worldTools.apply(type);
    }

    public static Object resolveService(Class<?> type, ConsoleCommands consoleCommands) {
        if (type == ConsoleCommands.class) {
            return consoleCommands;
        }
        return null;
    }

    /** A world with console disabled contributes no console targets or services. */
    public static McpToolRegistry worldRegistry(ConsoleCommands consoleCommands, ClassLoader loader) {
        return worldRegistry(consoleCommands, loader, type -> null);
    }

    /** The loader owns non-console targets independently of the console and its HTTP listener. */
    public static McpToolRegistry worldRegistry(ConsoleCommands consoleCommands, ClassLoader loader,
                                                Function<Class<?>, Object> worldTools) {
        return registry(loader, type -> resolveTool(type, consoleCommands, worldTools), consoleCommands);
    }

    /** The in-process agent only receives a companion command callback, never console services or broadcasts. */
    public static McpToolRegistry agentRegistry(Function<ConsoleCommandParam, ConsoleCommandResult> companion,
                                               ClassLoader loader, Function<Class<?>, Object> worldTools) {
        var commands = companion == null ? null : new ConsoleCommandMcpController(companion);
        return registry(loader, type -> type == ConsoleCommandMcpController.class
                ? commands : resolveTool(type, null, worldTools), null);
    }

    private static McpToolRegistry registry(ClassLoader loader, Function<Class<?>, Object> targets,
                                            ConsoleCommands console) {
        return McpToolContributions.load(loader).worldRegistry(targets,
                (entry, args) -> entry.invoke(args, ModJson.toMap(args)), type -> resolveService(type, console));
    }
}
