package mcbot.task;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

/** Dispatches independent calls once their prerequisite completes. */
public final class TaskCalls {
    private TaskCalls() {}

    public static <T> CompletableFuture<T> after(CompletableFuture<?> prerequisite, Executor worker, Callable<T> call) {
        return prerequisite.thenApplyAsync(ignored -> {
            try {
                return call.call();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new CompletionException(interrupted);
            } catch (Exception failure) {
                throw new CompletionException(failure);
            }
        }, worker);
    }
}
