package mcbot.forge.console;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.platform.console.ConsoleHost;

/** Bridges {@link ConsoleHost} to {@link McpToolDispatcher.Session}. */
final class ForgeConsoleMcpSession implements McpToolDispatcher.Session {
    private final ConsoleHost host;

    ForgeConsoleMcpSession(ConsoleHost host) {
        this.host = host;
    }

    @Override
    public <T> CompletableFuture<T> submit(Supplier<T> operation) {
        return host.submitOnServerThread(operation);
    }

    @Override
    public Executor worker() {
        return host.workers();
    }
}