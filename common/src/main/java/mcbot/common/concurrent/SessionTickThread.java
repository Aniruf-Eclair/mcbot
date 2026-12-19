package mcbot.common.concurrent;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Serial executor for one operated-entity session. Implemented by the active platform build
 * ({@code platform/forge}, {@code platform/neoforge}, …); not used from {@code mod/mcp} or
 * {@code mod/lua} compile graphs.
 */
public interface SessionTickThread {
    boolean isSameThread();

    <T> CompletableFuture<T> submit(Supplier<T> operation);

    CompletableFuture<Void> submit(Runnable operation);

    void execute(Runnable operation);
}