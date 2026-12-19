package mcbot.attention.wake;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicIntegerArray;
import mcbot.attention.exception.AttentionException;
import mcbot.attention.wake.constant.WakeLimits;
import mcbot.attention.wake.domain.WakeProposal;
import mcbot.attention.wake.domain.WakeSignal;
import mcbot.attention.wake.enums.WakeDecision;

/**
 * World-level shell around {@link WakeAttention}. {@code emit} is callable from any thread and never blocks:
 * it only captures the current scope epoch and offers the detached signal to a bounded queue, counting drops.
 * Server-thread {@link #tick(long)} drains that queue in bounded batches, validates scope, and returns each
 * ready proposal once. Scope changes clear pending state and advance the epoch so late signals are rejected.
 */
public final class WakeRuntime implements WakeSink, AutoCloseable {
    private final WakeAttention attention;
    private final ArrayBlockingQueue<QueuedSignal> queue;
    private final int queueCapacity;
    private final AtomicIntegerArray decisionCounts = new AtomicIntegerArray(WakeDecision.values().length);

    private volatile long epoch;
    private volatile boolean closed;
    private volatile boolean bound;
    private volatile String dimensionKey;
    private volatile long bindingGeneration;

    public WakeRuntime(WakeSourceRegistry registry) {
        this(registry, WakeLimits.QUEUE_CAPACITY, WakeLimits.MAX_ACTIVE_PROPOSALS, WakeLimits.DEFAULT_TTL_TICKS);
    }

    public WakeRuntime(WakeSourceRegistry registry, int queueCapacity) {
        this(registry, queueCapacity, WakeLimits.MAX_ACTIVE_PROPOSALS, WakeLimits.DEFAULT_TTL_TICKS);
    }

    public WakeRuntime(WakeSourceRegistry registry, int queueCapacity, int maxActiveProposals, int defaultTtlTicks) {
        if (queueCapacity <= 0) {
            throw new AttentionException("wake.invalid_limits", "queueCapacity must be positive");
        }
        this.attention = new WakeAttention(registry, maxActiveProposals, defaultTtlTicks);
        this.queue = new ArrayBlockingQueue<>(queueCapacity);
        this.queueCapacity = queueCapacity;
    }

    @Override
    public void emit(WakeSignal signal) {
        if (closed) {
            record(WakeDecision.REJECTED_CLOSED);
            return;
        }
        if (signal == null) {
            record(WakeDecision.REJECTED_INVALID);
            return;
        }
        long capturedEpoch = epoch;
        if (!queue.offer(new QueuedSignal(signal, capturedEpoch))) {
            record(WakeDecision.DROPPED_QUEUE_FULL);
        }
    }

    /**
     * Server-thread scope switch/rebind. Clears queued signals and active candidates, and advances the epoch so
     * signals captured under the previous scope are rejected. A blank dimension or non-positive generation leaves
     * the runtime unbound so subsequent signals are rejected with {@code REJECTED_SCOPE}.
     */
    public synchronized void setScope(String dimensionKey, long bindingGeneration) {
        if (closed) return;
        boolean valid = dimensionKey != null && !dimensionKey.isBlank() && bindingGeneration > 0;
        this.bound = valid;
        this.dimensionKey = valid ? dimensionKey : null;
        this.bindingGeneration = valid ? bindingGeneration : 0;
        queue.clear();
        epoch = epoch + 1;
        attention.setScope(this.dimensionKey, this.bindingGeneration);
    }

    /** Leaves the runtime unbound. */
    public void unbind() {
        setScope(null, 0);
    }

    /**
     * Server-thread tick: drains the bounded queue into {@link WakeAttention} at {@code serverTick}, then prunes
     * expired candidates and returns all ready proposals in wake order. Returned proposals are removed and never
     * returned twice.
     */
    public synchronized List<WakeProposal> tick(long serverTick) {
        if (closed || serverTick < 0) return List.of();
        QueuedSignal item;
        while ((item = queue.poll()) != null) {
            if (item.epoch != epoch) {
                record(WakeDecision.REJECTED_STALE);
                continue;
            }
            if (item.signal == null) {
                record(WakeDecision.REJECTED_INVALID);
                continue;
            }
            record(attention.intake(item.signal, serverTick));
        }
        return attention.drainReady(serverTick);
    }

    /** Alias of {@link #tick(long)} for callers that poll per server tick. */
    public List<WakeProposal> poll(long serverTick) {
        return tick(serverTick);
    }

    public synchronized int revoke(String sourceId, String subject, String taskId) {
        return attention.revoke(sourceId, subject, taskId);
    }

    public synchronized int revoke(String sourceId, String subject, String taskId, String eventId) {
        return attention.revoke(sourceId, subject, taskId, eventId);
    }

    public synchronized int revokeEvent(String eventId) {
        return attention.revokeEvent(eventId);
    }

    public synchronized int revokeEvent(String sourceId, String eventId) {
        return attention.revokeEvent(sourceId, eventId);
    }

    /** Clears queue, active proposals, scope, attention counters, and advances the epoch. */
    public synchronized void reset() {
        if (closed) return;
        queue.clear();
        epoch = epoch + 1;
        bound = false;
        dimensionKey = null;
        bindingGeneration = 0;
        attention.reset();
        for (int i = 0; i < decisionCounts.length(); i++) decisionCounts.set(i, 0);
    }

    /** Idempotent close: drops queued work and clears active proposals. Later emits are rejected as closed. */
    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        queue.clear();
        epoch = epoch + 1;
        attention.reset();
    }

    private void record(WakeDecision decision) {
        decisionCounts.incrementAndGet(decision.ordinal());
    }

    public boolean isClosed() {
        return closed;
    }

    public boolean isBound() {
        return bound;
    }

    public String dimensionKey() {
        return dimensionKey;
    }

    public long bindingGeneration() {
        return bindingGeneration;
    }

    public long epoch() {
        return epoch;
    }

    public int queuedCount() {
        return queue.size();
    }

    public int queueCapacity() {
        return queueCapacity;
    }

    public int activeProposalCount() {
        return attention.activeCount();
    }

    public int count(WakeDecision decision) {
        return decision == null ? 0 : decisionCounts.get(decision.ordinal());
    }

    public Map<WakeDecision, Integer> decisionCounts() {
        var copy = new EnumMap<WakeDecision, Integer>(WakeDecision.class);
        for (WakeDecision decision : WakeDecision.values()) {
            copy.put(decision, decisionCounts.get(decision.ordinal()));
        }
        return Collections.unmodifiableMap(copy);
    }

    public int expiredCount() {
        return attention.expiredCount();
    }

    public int revokedCount() {
        return attention.revokedCount();
    }

    private static final class QueuedSignal {
        private final WakeSignal signal;
        private final long epoch;

        private QueuedSignal(WakeSignal signal, long epoch) {
            this.signal = signal;
            this.epoch = epoch;
        }
    }
}
