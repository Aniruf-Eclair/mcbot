package mcbot.agent.task;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;

/** Launch after the current reply. An urgent launch can pass queued chat, but never preempts a live turn. */
@RequiredArgsConstructor
public final class AgentCompactionQueue implements ChatCompactionDispatcher, CancellableWork {
    private final AgentQueryQueue owner;
    private final AtomicReference<Object> idleJob = new AtomicReference<>();
    private final AgentQueryQueue summaries = new AgentQueryQueue("agent-compaction", "mcbot-agent-compaction");

    @Override
    public void submit(boolean priority, Supplier<Runnable> compute) {
        owner.submit(() -> summaries.submit(() -> owner.submit(compute.get(), true)), priority);
    }

    @Override
    public void submitIdle(Supplier<Runnable> compute) {
        owner.submitIdle(() -> {
            Object ticket = new Object();
            if (!idleJob.compareAndSet(null, ticket)) return;
            summaries.submit(() -> {
                try {
                    Runnable commit = compute.get();
                    if (commit != null && idleJob.get() == ticket) owner.submitIdle(commit);
                } finally {
                    idleJob.compareAndSet(ticket, null);
                }
            });
        });
    }

    @Override
    public void cancelAll() {
        idleJob.set(null);
        summaries.cancelAll();
    }

    @Override
    public void close() {
        idleJob.set(null);
        summaries.close();
    }
}
