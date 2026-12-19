package mcbot.platform.console;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Loader-neutral execution host for the console product: submit work on the dedicated server thread
 * and offload blocking I/O to a worker pool. Used by console adapters (MCP HTTP today; others later) —
 * not MCP-specific.
 */
public interface ConsoleHost {
    <T> CompletableFuture<T> submitOnServerThread(Supplier<T> operation);

    Executor workers();
}