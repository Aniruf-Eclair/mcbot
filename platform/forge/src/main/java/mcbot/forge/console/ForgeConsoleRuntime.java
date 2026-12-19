package mcbot.forge.console;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.log.mcp.PublicLogMcpTools;
import mcbot.agent.integration.mcp.AgentToolSource;
import mcbot.agent.integration.mcp.AgentWorldMcpTools;
import mcbot.mcp.http.WorldMcpLoopback;
import mcbot.platform.console.Console;
import mcbot.platform.console.ConsoleMcpWiring;
import mcbot.platform.storage.Storage;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** One server-thread host, separate command authority for the agent and optional admin listener. */
public final class ForgeConsoleRuntime implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(ForgeConsoleRuntime.class);
    private static volatile ForgeConsoleRuntime active;

    private final Path marker;
    private final ExecutorService workers;
    private final AgentToolSource source;
    private final WorldMcpLoopback mcpLoopback;

    private ForgeConsoleRuntime(MinecraftServer server, ForgeConsoleServerConfig.Settings settings) {
        var context = ForgePlatformContext.get();
        var queries = context.anirufQueries();
        var worldTools = AgentWorldMcpTools.table(queries.getQueue(), queries.getPerception(),
                context.sceneReferences(),
                context.looks().lookControl(context.players(), server::execute),
                context.moves(), server::execute, context.tasks());
        marker = Storage.instance().mcpMarkerFile();
        workers = Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task, "mcbot-console-mcp");
            thread.setDaemon(true);
            return thread;
        });
        var session = new ForgeConsoleMcpSession(new ForgeConsoleHost(server, workers));
        source = new AgentToolSource(session, worldTools,
                settings.consoleEnabled() ? new ForgeAnirufCommands(server, context)::run : null);
        mcpLoopback = settings.consoleEnabled() ? listen(server, settings.mcpPort(), session, worldTools) : null;
    }

    private WorldMcpLoopback listen(MinecraftServer server, int port, ForgeConsoleMcpSession session,
                                    Function<Class<?>, Object> worldTools) {
        try {
            var console = Console.commands();
            // This overload creates and closes the admin dispatcher with the listener.
            return new WorldMcpLoopback(server.getWorldData().getLevelName(), port, marker,
                    ForgeConsoleRuntime.class.getClassLoader(),
                    type -> ConsoleMcpWiring.resolveTool(type, console, worldTools),
                    type -> ConsoleMcpWiring.resolveService(type, console), session, PublicLogMcpTools::wrap);
        } catch (IOException | RuntimeException e) {
            LOG.error("Failed to start console MCP HTTP. In-process tools remain available.", e);
            return null;
        }
    }

    public static AgentToolSource start(MinecraftServer server) {
        stopQuietly();
        var settings = ForgeConsoleServerConfig.read(server);
        if (!settings.consoleEnabled()) LOG.info("Console disabled by serverconfig (consoleEnabled=false)");
        var runtime = new ForgeConsoleRuntime(server, settings);
        active = runtime;
        return runtime.source;
    }

    public static void stopQuietly() {
        var runtime = active;
        active = null;
        if (runtime != null) {
            try {
                runtime.close();
            } catch (Exception e) {
                LOG.warn("Error while stopping console runtime", e);
            }
        }
    }

    @Override
    public void close() {
        try {
            if (mcpLoopback != null) mcpLoopback.close();
        } finally {
            workers.shutdownNow();
            if (mcpLoopback != null) {
                try {
                    Files.deleteIfExists(marker);
                } catch (IOException e) {
                    LOG.debug("Could not remove MCP marker {}", marker, e);
                }
            }
        }
    }
}
