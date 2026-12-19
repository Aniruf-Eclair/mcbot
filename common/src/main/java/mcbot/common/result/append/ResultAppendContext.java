package mcbot.common.result.append;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import lombok.RequiredArgsConstructor;
import mcbot.common.basic.BasicResult;
import mcbot.common.exception.CommonException;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.common.result.append.enums.AppendPosition;
import mcbot.common.result.append.enums.AppendStatus;

/**
 * Create one context before binding and pass it explicitly to asynchronous work.
 * Appends and terminal operations on the same call are serialized. The first terminal operation
 * closes the context and all its descendants. Later writes and repeated finishes are rejected.
 */
public final class ResultAppendContext {
    private final ResultAppendContext parent;
    private final ResultAppendScope scope;
    private final Object lock;
    // Parents precede their children. Keys never call equals/hashCode on business objects.
    private final Map<Entry<String, String>, Event> events = new LinkedHashMap<>();
    private boolean closed;

    public ResultAppendContext() {
        this(null, new Object());
    }

    ResultAppendContext(ResultAppendScope scope, Object lock) {
        parent = null;
        this.scope = scope;
        this.lock = lock;
    }

    private ResultAppendContext(ResultAppendContext parent) {
        this.parent = parent;
        scope = parent.scope;
        lock = parent.lock;
    }

    /**
     * Collect a subcall before its subject exists. Publish it with parent.append(relation, child).
     * Pending subcalls are private to their collectors and reserve no events in the parent.
     */
    public ResultAppendContext child() {
        synchronized (lock) {
            requireOpen();
            return new ResultAppendContext(this);
        }
    }

    /** Returns false for a repeated (source, id). The first accepted relation wins. */
    public boolean append(ResultAppend relation) {
        return append(relation, null);
    }

    /**
     * Attach and close a direct child atomically. A repeated event keeps its original location and
     * accepts new descendants. Returns true if any event was added, false for an entirely repeated
     * branch. A rejected attachment leaves both collectors unchanged.
     */
    public boolean append(ResultAppend relation, ResultAppendContext child) {
        synchronized (lock) {
            requireOpen();
            validate(relation);
            if (child == null) {
                return events.putIfAbsent(key(relation), new Event(relation, null)) == null;
            }
            if (child.parent != this)
                throw new CommonException("common.append.invalid_child", "只能关联本次调用的直接子调用。");
            child.requireOpen();
            child.checkSubject(relation.getResult());

            boolean added = merge(relation, child);
            child.closed = true;
            return added;
        }
    }

    // Called under the call lock. A scope merges at the root without inventing a parent relation.
    // Stage the whole branch because a merge can introduce an ancestor further down.
    boolean merge(ResultAppend relation, ResultAppendContext source) {
        var additions = new LinkedHashMap<Entry<String, String>, Event>();
        Event subject = relation == null ? null : stage(relation, null, additions);
        for (var event : source.events.values()) {
            Event owner = subject;
            if (event.parent != null) {
                var key = key(event.parent.relation);
                owner = additions.getOrDefault(key, events.get(key));
            }
            stage(event.relation, owner, additions);
        }
        events.putAll(additions);
        return !additions.isEmpty();
    }

    // Rebuild only explicit relation edges. Target lookups are deferred to the reader at each level.
    static ResultAppendManager<?> forRelation(ResultAppendManager<?> owner, ResultAppend relation,
                                              ResultAppendManager<?> direct) {
        if (owner.collectedChildren(relation).isEmpty()) return direct;
        var combined = new ResultAppendContext();
        combined.include(owner, relation, null);
        if (direct != null) combined.include(direct, null, null);
        return combined.complete(relation.getResult());
    }

    /** Preserve original collection order, including ties between out-of-range field positions. */
    static ResultAppendContext copyOf(ResultAppendManager<?> source) {
        var copy = new ResultAppendContext();
        if (source != null) copy.include(source, null, null);
        return copy;
    }

    private void include(ResultAppendManager<?> source, ResultAppend parent, Event owner) {
        for (var child : source.collectedChildren(parent)) {
            var event = stage(child, owner, events);
            include(source, child, event);
        }
    }

    private Event stage(ResultAppend relation, Event owner, Map<Entry<String, String>, Event> additions) {
        for (var ancestor = owner; ancestor != null; ancestor = ancestor.parent) {
            if (ancestor.relation.getResult() == relation.getResult()) throw cycle();
        }
        var key = key(relation);
        var existing = events.get(key);
        if (existing != null) return existing;
        return additions.computeIfAbsent(key, ignored -> new Event(relation, owner));
    }

    /**
     * Bind any BasicResult directly, including an existing nested result such as
     * {@code call.complete(scene.getNearby())}. No enclosing object or field path is needed.
     * A context created by {@link ResultAppendScope#context()} also publishes its events to
     * that scope. The returned manager still represents just this context.
     * Invalid subjects leave collection open for retry or failure.
     */
    public <T extends BasicResult> ResultAppendManager<T> complete(T result) {
        return finish(result, AppendStatus.COMPLETED);
    }

    /** Expose collected explanations when a call fails before producing a subject. */
    public ResultAppendManager<BasicResult> fail() {
        return finish(null, AppendStatus.FAILED);
    }

    public ResultAppendManager<BasicResult> cancel() {
        return finish(null, AppendStatus.CANCELLED);
    }

    private <T extends BasicResult> ResultAppendManager<T> finish(T result, AppendStatus status) {
        synchronized (lock) {
            requireOpen();
            if (status == AppendStatus.COMPLETED) {
                checkSubject(result);
                if (scope != null && parent == null && !events.isEmpty()) scope.publish(result, this);
            }
            closed = true;
        }
        // After closing, the event index can no longer change. Build the view outside the lock.
        var children = new IdentityHashMap<ResultAppend, List<ResultAppend>>();
        for (var event : events.values()) {
            var owner = event.parent == null ? null : event.parent.relation;
            children.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(event.relation);
        }
        return new ResultAppendManager<>(result, status, children);
    }

    private void requireOpen() {
        if (scope != null) scope.requireOpen();
        for (var call = this; call != null; call = call.parent) {
            if (call.closed) throw new CommonException("common.append.closed", "本次结果收集已结束。");
        }
    }

    private void checkSubject(BasicResult subject) {
        requireSubject(subject);
        for (var event : events.values()) {
            if (event.relation.getResult() == subject) throw cycle();
        }
    }

    static void requireSubject(BasicResult subject) {
        if (subject == null) throw new CommonException("common.append.missing_subject", "缺少主体结果。");
    }

    static CommonException cycle() {
        return new CommonException("common.append.cycle", "附加结果不能指向自身或祖先。");
    }

    private static Entry<String, String> key(ResultAppend relation) {
        return Map.entry(relation.getSource(), relation.getId());
    }

    private static void validate(ResultAppend relation) {
        if (relation == null || relation.getResult() == null || relation.getPosition() == null
                || relation.getPriority() == null || relation.getSource() == null || relation.getSource().isBlank()
                || relation.getId() == null || relation.getId().isBlank()) {
            throw new CommonException("common.append.invalid_relation", "附加结果、来源、事件标识、位置和优先级必须完整。");
        }
        Integer index = relation.getFieldIndex();
        if (relation.getPosition() == AppendPosition.AT_FIELD ? index == null || index < 1 : index != null) {
            throw new CommonException("common.append.invalid_position", "仅按字段定位时须提供从 1 开始的字段序号。");
        }
    }

    @RequiredArgsConstructor
    private static final class Event {
        private final ResultAppend relation;
        private final Event parent;
    }
}
