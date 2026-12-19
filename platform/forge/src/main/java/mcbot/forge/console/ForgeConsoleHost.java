package mcbot.forge.console;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import mcbot.platform.console.ConsoleHost;
import net.minecraft.server.MinecraftServer;

/** Forge {@link ConsoleHost}: server thread via {@link MinecraftServer#execute}. */
final class ForgeConsoleHost implements ConsoleHost {
    private final Executor server;
    private final Executor workers;

    ForgeConsoleHost(MinecraftServer server, Executor workers) {
        this.server = server::execute;
        this.workers = workers;
    }

    @Override
    public <T> CompletableFuture<T> submitOnServerThread(Supplier<T> operation) {
        // Cancelling a pending submission must also skip its side effects on the server thread.
        return CompletableFuture.supplyAsync(operation, server);
    }

    @Override
    public Executor workers() {
        return workers;
    }
}