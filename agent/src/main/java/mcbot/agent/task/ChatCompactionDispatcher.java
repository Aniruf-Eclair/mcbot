package mcbot.agent.task;

import java.util.function.Supplier;

/** Compute off the owner lane. Run the returned commit exclusively on the owning save's queue. */
@FunctionalInterface
public interface ChatCompactionDispatcher {
    void submit(boolean priority, Supplier<Runnable> compute);

    /** Optional local-only work on an idle owner lane. */
    default void submitIdle(Supplier<Runnable> compute) {}
}
