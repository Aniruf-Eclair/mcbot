package mcbot.mcp.http;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import mcbot.McpToolContributions;
import mcbot.mcp.debug.McpDebug;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.mcp.rpc.McpController;
import mcbot.mcp.wire.ModJson;

/** Loopback MCP HTTP bootstrap: contributions, registry, dispatcher, {@link BodyMcp}. */
public final class WorldMcpLoopback implements AutoCloseable {
    private final BodyMcp bodyMcp;
    private final McpToolDispatcher ownedDispatcher;

    public WorldMcpLoopback(
            String worldName,
            int port,
            Path marker,
            ClassLoader contributionsLoader,
            Function<Class<?>, Object> toolFactory,
            Function<Class<?>, Object> serviceFactory,
            McpToolDispatcher.Session session)
            throws IOException {
        this(worldName, port, marker, contributionsLoader, toolFactory, serviceFactory, session, null);
    }

    public WorldMcpLoopback(
            String worldName,
            int port,
            Path marker,
            ClassLoader contributionsLoader,
            Function<Class<?>, Object> toolFactory,
            Function<Class<?>, Object> serviceFactory,
            McpToolDispatcher.Session session,
            UnaryOperator<McpController.Tools> toolsDecorator)
            throws IOException {
        McpToolContributions contributions = McpToolContributions.load(contributionsLoader);
        McpToolRegistry registry = contributions.worldRegistry(
                toolFactory,
                (entry, args) -> entry.invoke(args, ModJson.toMap(args)),
                serviceFactory);
        ownedDispatcher = new McpToolDispatcher(registry, session);
        bodyMcp = listen(worldName, port, marker, ownedDispatcher, toolsDecorator);
    }

    /** Attach optional HTTP to an existing world dispatcher. Its owner controls the catalog lifetime. */
    public WorldMcpLoopback(String worldName, int port, Path marker, McpToolDispatcher dispatcher,
                            UnaryOperator<McpController.Tools> toolsDecorator) throws IOException {
        ownedDispatcher = null;
        bodyMcp = listen(worldName, port, marker, dispatcher, toolsDecorator);
    }

    private static BodyMcp listen(String worldName, int port, Path marker, McpToolDispatcher dispatcher,
                                  UnaryOperator<McpController.Tools> toolsDecorator) throws IOException {
        McpDebug debug = new McpDebug(worldName, dispatcher.snapshot().getEpoch(), System::nanoTime);
        McpController.Tools tools = toolsDecorator == null ? dispatcher : toolsDecorator.apply(dispatcher);
        McpController controller = new McpController(debug, tools);
        return new BodyMcp(debug, controller, port, marker);
    }

    @Override
    public void close() {
        if (ownedDispatcher != null) ownedDispatcher.close();
        bodyMcp.close();
    }
}
