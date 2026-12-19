package mcbot.agent.session;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import mcbot.agent.AgentHost;
import mcbot.agent.task.AgentCompactionQueue;
import mcbot.agent.task.AgentQueryQueue;
import mcbot.agent.task.CancellableWork;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The server thread revokes a generation immediately. Only the serial owner replaces its chat state. */
public final class PublicChatLifecycle implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(PublicChatLifecycle.class);
    private final AgentHost host;
    private final CancellableWork dependentWork;
    private final AgentQueryQueue tasks = new AgentQueryQueue();
    private final AgentCompactionQueue compactions = new AgentCompactionQueue(tasks);
    private final Map<Object, QueryTask> queries = new LinkedHashMap<>();
    private final CopyOnWriteArrayList<Runnable> settledListeners = new CopyOnWriteArrayList<>();
    private PublicChatSession session;
    private Object environmentToken;
    private AtomicBoolean environmentCancelled;
    private volatile long generation;
    private final AtomicBoolean pendingSilence = new AtomicBoolean();
    private CompletableFuture<Boolean> pendingReset;
    private boolean active;
    private boolean closed;

    public PublicChatLifecycle(AgentHost host, CancellableWork dependentWork) {
        this.host = host;
        this.dependentWork = dependentWork;
        this.active = host.isActive();
    }

    /** Admission result for an idle-checked query submission. */
    public enum QueryAdmission {
        ACCEPTED,
        BUSY,
        REJECTED
    }

    /** Callbacks executed by the serial owner for one admitted autonomous query. */
    public interface QueryTask {
        void run(long ticket, BooleanSupplier cancelled);

        void unavailable();

        default void cancelled() {}

        default void settled() {}
    }

    public long generation() {
        return generation;
    }

    public synchronized boolean isClosed() {
        return closed;
    }

    public synchronized boolean isActive() {
        return !closed && active;
    }

    /** True while at least one player or autonomous query is active or queued on the serial lane. */
    public synchronized boolean busy() {
        return !queries.isEmpty();
    }

    public void onSettled(Runnable listener) {
        if (listener != null) settledListeners.add(listener);
    }

    /** Open on the serial lane, after earlier requests and any pending archive rotation. */
    public void submit(long ticket, Runnable turn, Runnable unavailable) {
        Object token = new Object();
        synchronized (this) {
            if (closed) return;
            cancelEnvironmentLocked();
            queries.put(token, null);
            tasks.submit(() -> {
                try {
                    if (openWorkspace(ticket)) turn.run();
                    else unavailable.run();
                } finally {
                    settled(token, null);
                }
            });
        }
    }

    /** Atomically check idle/active state, capture the generation and queue one autonomous turn. */
    public synchronized QueryAdmission submitQuery(Object token, QueryTask task) {
        if (token == null || task == null) return QueryAdmission.REJECTED;
        if (closed || !active) return QueryAdmission.REJECTED;
        if (!queries.isEmpty()) return QueryAdmission.BUSY;
        long ticket = generation;
        var cancelled = new AtomicBoolean();
        environmentToken = token;
        environmentCancelled = cancelled;
        queries.put(token, task);
        tasks.submit(() -> {
            try {
                if (ticket != generation || cancelled.get()) {
                    task.cancelled();
                    return;
                }
                if (openWorkspace(ticket)) task.run(ticket, cancelled::get);
                else if (ticket != generation || cancelled.get()) task.cancelled();
                else task.unavailable();
            } finally {
                settled(token, task);
            }
        });
        return QueryAdmission.ACCEPTED;
    }

    /** Player turns preempt a running autonomous query at its next safe boundary, never another player. */
    private void cancelEnvironmentLocked() {
        if (environmentToken != null && environmentCancelled != null) {
            environmentCancelled.set(true);
        }
    }

    /** Materialize the session only after the caller has resolved its model configuration. */
    public PublicChatSession session() {
        if (session == null) {
            session = new PublicChatSession(host.workspace().transcript(), compactions, host.contextProtection());
        }
        return session;
    }

    public void activate() {
        synchronized (this) {
            if (closed) return;
            active = true;
            long ticket = generation;
            tasks.submit(() -> openWorkspace(ticket));
        }
    }

    public void silence() {
        List<QueryTask> cancelled;
        synchronized (this) {
            active = false;
            cancelled = cancelTurnsLocked();
            // A reset after a quick rejoin can cancel the queued cleanup before it runs.
            pendingSilence.set(true);
            tasks.submit(this::finishSilence);
        }
        notifyCancelled(cancelled);
        notifySettled();
    }

    /** Only the serial owner releases the previous activation's borrowed handles. */
    private void finishSilence() {
        if (!pendingSilence.getAndSet(false)) return;
        session = null;
        host.silence();
    }

    /** Called on the server thread. Revoke old work now, rotate on the owner before the next message. */
    public CompletionStage<Boolean> resetContext() {
        List<QueryTask> cancelled;
        CompletableFuture<Boolean> result;
        synchronized (this) {
            if (closed) return CompletableFuture.completedFuture(false);
            cancelled = cancelTurnsLocked();
            long ticket = generation;
            result = new CompletableFuture<>();
            pendingReset = result;
            tasks.submit(() -> result.complete(archiveContext(ticket)));
        }
        notifyCancelled(cancelled);
        notifySettled();
        return result.minimalCompletionStage();
    }

    private boolean archiveContext(long ticket) {
        if (!openWorkspace(ticket)) return false;
        // Even a failed rotation must discard the cancelled session's pending frames and summaries.
        session = null;
        try {
            host.contextProtection().bumpSessionGeneration();
            host.workspace().archiveContext();
            return ticket == generation;
        } catch (IOException | RuntimeException error) {
            LOG.warn("Agent context archive failed ({})", error.getClass().getSimpleName());
            return false;
        }
    }

    private List<QueryTask> cancelTurnsLocked() {
        List<QueryTask> cancelled = invalidateLocked();
        tasks.cancelAll();
        compactions.cancelAll();
        if (dependentWork != null) dependentWork.cancelAll();
        return cancelled;
    }

    private List<QueryTask> invalidateLocked() {
        generation++;
        // A queued reset may never start after cancellation or shutdown.
        if (pendingReset != null) pendingReset.complete(false);
        pendingReset = null;
        var cancelled = new ArrayList<QueryTask>();
        for (QueryTask task : queries.values()) {
            if (task != null) cancelled.add(task);
        }
        queries.clear();
        environmentToken = null;
        environmentCancelled = null;
        return cancelled;
    }

    private void settled(Object token, QueryTask task) {
        synchronized (this) {
            if (!queries.containsKey(token)) return;
            queries.remove(token);
            if (token == environmentToken) {
                environmentToken = null;
                environmentCancelled = null;
            }
        }
        if (task != null) runSafely(task::settled);
        notifySettled();
    }

    private void notifyCancelled(List<QueryTask> cancelled) {
        for (QueryTask task : cancelled) runSafely(task::cancelled);
    }

    private void notifySettled() {
        for (Runnable listener : settledListeners) runSafely(listener);
    }

    private static void runSafely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException error) {
            LOG.warn("Agent query listener failed ({})", error.getClass().getSimpleName());
        }
    }

    private boolean openWorkspace(long ticket) {
        if (ticket != generation) return false;
        try {
            finishSilence();
            host.activate();
            // Shutdown never waits for directory creation on the server thread.
            if (ticket != generation) {
                host.close();
                return false;
            }
            synchronized (this) {
                if (ticket != generation) return false;
                active = true;
            }
            return true;
        } catch (IOException | RuntimeException error) {
            LOG.warn("Agent workspace unavailable ({})", error.getClass().getSimpleName());
            return false;
        }
    }

    @Override
    public void close() {
        List<QueryTask> cancelled;
        synchronized (this) {
            if (closed) return;
            closed = true;
            active = false;
            cancelled = invalidateLocked();
            tasks.close();
            compactions.close();
            if (dependentWork != null) dependentWork.close();
            if (host.isActive()) host.close();
        }
        notifyCancelled(cancelled);
        notifySettled();
        settledListeners.clear();
    }
}
