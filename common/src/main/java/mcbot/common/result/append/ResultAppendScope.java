package mcbot.common.result.append;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import mcbot.common.basic.BasicResult;
import mcbot.common.exception.CommonException;
import mcbot.common.result.append.domain.ResultAppend;

/**
 * One invocation's attachments, keyed by target identity. Pass this scope explicitly to workers.
 * Freeze before reading the returned object graph and close on failure or cancellation.
 * The scope never traverses business objects. The reader guards recursion across targets.
 */
public final class ResultAppendScope implements AutoCloseable {
    private final Object lock = new Object();
    private Map<BasicResult, ResultAppendContext> targets;
    private boolean closed;

    /** Append directly to an existing target. The first (source, id) per target wins. */
    public boolean append(BasicResult target, ResultAppend relation) {
        synchronized (lock) {
            requireOpen();
            ResultAppendContext.requireSubject(target);
            if (relation != null && relation.getResult() == target) throw ResultAppendContext.cycle();
            var existing = targets == null ? null : targets.get(target);
            if (existing != null) return existing.append(relation);
            var collector = new ResultAppendContext();
            collector.append(relation);
            targets().put(target, collector);
            return true;
        }
    }

    /**
     * Collect before a target exists. Only complete(target) publishes to this scope, in completion
     * order relative to other publications. Unfinished contexts are excluded from the snapshot.
     */
    public ResultAppendContext context() {
        synchronized (lock) {
            requireOpen();
            return new ResultAppendContext(this, lock);
        }
    }

    // Called by a scoped context under the shared lock, after checking the target and its ancestors.
    void publish(BasicResult target, ResultAppendContext source) {
        targets().computeIfAbsent(target, ignored -> new ResultAppendContext()).merge(null, source);
    }

    private Map<BasicResult, ResultAppendContext> targets() {
        if (targets == null) targets = new IdentityHashMap<>();
        return targets;
    }

    /** Atomically stop accepting writes and return the only snapshot of this invocation. */
    public Snapshot freeze() {
        Map<BasicResult, ResultAppendContext> collected;
        synchronized (lock) {
            requireOpen();
            collected = targets;
            close();
        }
        if (collected == null) return new Snapshot(Collections.emptyMap());
        var views = new IdentityHashMap<BasicResult, ResultAppendManager<?>>(collected.size());
        collected.forEach((target, collector) -> views.put(target, collector.complete(target)));
        return new Snapshot(Collections.unmodifiableMap(views));
    }

    /** Idempotent. Discard unpublished work and release the scope's target references. */
    @Override public void close() {
        synchronized (lock) {
            closed = true;
            targets = null;
        }
    }

    void requireOpen() {
        if (closed) throw new CommonException("common.append.closed", "本次结果收集已结束。");
    }

    /** Immutable identity index. Business objects retain their original references. */
    public static final class Snapshot {
        private final Map<BasicResult, ResultAppendManager<?>> views;

        private Snapshot(Map<BasicResult, ResultAppendManager<?>> views) {
            this.views = views;
        }

        public boolean isEmpty() {
            return views.isEmpty();
        }

        /** Returns null if this exact instance received no attachments. */
        public ResultAppendManager<?> viewOf(BasicResult target) {
            return views.get(target);
        }

        /** Derive a display snapshot without reopening the call. A duplicate key returns this snapshot. */
        public Snapshot withAppend(BasicResult target, ResultAppend relation) {
            ResultAppendContext.requireSubject(target);
            if (relation != null && relation.getResult() == target) throw ResultAppendContext.cycle();
            var collector = ResultAppendContext.copyOf(viewOf(target));
            if (!collector.append(relation)) return this;
            var copy = new IdentityHashMap<>(views);
            copy.put(target, collector.complete(target));
            return new Snapshot(Collections.unmodifiableMap(copy));
        }

        /**
         * When visiting an attachment from this snapshot, combine its own children with events
         * published directly to its result. Local children come first for duplicate keys and ties.
         * Other occurrences of the same object keep their original views. Returns null if empty.
         */
        public ResultAppendManager<?> viewOf(ResultAppendManager<?> owner, ResultAppend relation) {
            if (owner == null || relation == null)
                throw new CommonException("common.append.invalid_relation", "请提供附加关系及其所属的结果视图。");
            return ResultAppendContext.forRelation(owner, relation, viewOf(relation.getResult()));
        }
    }
}
