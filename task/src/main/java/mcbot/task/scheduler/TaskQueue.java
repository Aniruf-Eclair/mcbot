package mcbot.task.scheduler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.task.TaskException;
import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskSpec;
import mcbot.task.spec.TaskStatus;

/** One session queue with independently scheduled resources. All writes, including handler acknowledgement, are serialized. */
public final class TaskQueue {
    public enum Priority { NORMAL, FIRST }

    public record View(
            @InfoParam({ParamTag.STATUS, ParamTag.COLLECTION}) List<TaskSnapshot> running,
            @InfoParam({ParamTag.STATUS, ParamTag.COLLECTION}) List<TaskSnapshot> queued,
            @InfoParam({ParamTag.STATUS, ParamTag.COLLECTION}) List<TaskSnapshot> inactive) {
        public View(
                @InfoParam(ParamTag.CURRENT) Optional<TaskSnapshot> current,
                @InfoParam({ParamTag.STATUS, ParamTag.COLLECTION}) List<TaskSnapshot> queued,
                @InfoParam({ParamTag.STATUS, ParamTag.COLLECTION}) List<TaskSnapshot> inactive) {
            this(current.stream().toList(), queued, inactive);
        }

        /** First dispatched task still running, for callers displaying one foreground task. */
        @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
        public Optional<TaskSnapshot> current() { return running.stream().findFirst(); }
    }

    private final String session;
    private final Map<Class<? extends TaskSpec>, TaskHandler<?>> handlers;
    private final TaskList store;
    private final TaskSchedulingPolicy schedulingPolicy;
    private final TaskSessionStartGate sessionStartGate;
    private final TaskSessionLifecycle sessionLifecycle;
    private Boolean paused = false;

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    public synchronized List<TaskSnapshot> running() {
        return store.runningIds().stream().map(id -> require(id)).toList();
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    public synchronized Optional<TaskSnapshot> running(@InfoParam(ParamTag.IDENTITY) Long id) {
        return store.get(id).filter(task -> task.status() == TaskStatus.RUNNING);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    public synchronized Optional<TaskSnapshot> current() {
        return store.runningIds().stream().findFirst().flatMap(store::get);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    public synchronized TaskSnapshot get(@InfoParam(ParamTag.IDENTITY) Long id) { return require(id); }

    public synchronized Boolean issued(Long id) { return id != null && id > 0 && id < store.nextId(); }

    /** Allocates an ID for a background operation that does not use the task executor. */
    public synchronized long reserveId() { return store.reserveId(); }

    public synchronized Boolean paused() { return paused; }

    @InfoMethod({MethodTag.TASK, MethodTag.STATE})
    public synchronized boolean hasRunnableWork() {
        return !store.runningIds().isEmpty() || iterableReady().stream().anyMatch(id -> require(id).status() != TaskStatus.HELD);
    }

    /** Returns matching work to the front without losing completed steps or pausing other work. */
    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized void yieldRunning(Predicate<TaskSnapshot> shouldYield) {
        var active = new ArrayList<>(store.runningIds());
        Collections.reverse(active);
        for (var id : active) {
            if (shouldYield.test(require(id))) enqueue(interrupt(id), Priority.FIRST);
        }
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized void pause() { yieldRunning(task -> true); paused = true; }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized void unpause() { paused = false; }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized void hold(@InfoParam(ParamTag.IDENTITY) Long id) {
        var task = pending(id);
        if (store.containsRunning(id)) {
            task = interrupt(id);
            store.enqueueReady(id, true);
        } else if (!containsReady(id)) store.enqueueReady(id, false);
        transition(task, TaskStatus.HELD);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized void moveFirst(@InfoParam(ParamTag.IDENTITY) Long id,
            @InfoParam(ParamTag.CONSTRAINT) Boolean preempt) {
        var task = pending(id);
        if (store.containsRunning(id)) return;
        if (preempt) yieldRunning(schedulingPolicy.preemptFilterForIncoming(task.spec(), true));
        store.removeReady(id);
        enqueue(task, Priority.FIRST);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    public synchronized TaskSnapshot end(@InfoParam(ParamTag.IDENTITY) Long id,
            @InfoParam(ParamTag.STATUS) TaskStatus status) {
        if (status != TaskStatus.BLOCKED && status != TaskStatus.CANCELLED)
            throw new TaskException(TaskException.INVALID_ARGUMENT, "Expected blocked or cancelled");
        var task = pending(id);
        if (store.containsRunning(id)) task = interrupt(id);
        store.removeReady(id);
        return transition(task, status);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    private TaskSnapshot pending(@InfoParam(ParamTag.IDENTITY) Long id) {
        var task = require(id);
        if (task.status().terminal()) throw new TaskException(TaskException.INVALID_STATE, "Task is finished");
        return task;
    }

    TaskQueue(String session, Map<Class<? extends TaskSpec>, TaskHandler<?>> handlers, TaskList store) {
        this(session, handlers, store, TaskSchedulingPolicy.BY_RESOURCE, null, null);
    }

    TaskQueue(String session, Map<Class<? extends TaskSpec>, TaskHandler<?>> handlers, TaskList store,
              @InfoParam(ParamTag.CONSTRAINT) TaskSchedulingPolicy schedulingPolicy) {
        this(session, handlers, store, schedulingPolicy, null, null);
    }

    TaskQueue(String session, Map<Class<? extends TaskSpec>, TaskHandler<?>> handlers, TaskList store,
              @InfoParam(ParamTag.CONSTRAINT)
              TaskSchedulingPolicy schedulingPolicy, TaskSessionStartGate sessionStartGate,
              TaskSessionLifecycle sessionLifecycle) {
        this.session = session;
        this.handlers = handlers;
        this.store = store;
        this.schedulingPolicy = TaskException.required(schedulingPolicy, "schedulingPolicy");
        this.sessionStartGate = sessionStartGate;
        this.sessionLifecycle = sessionLifecycle;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized TaskSnapshot create(
            @InfoParam(ParamTag.CONSTRAINT) TaskSpec spec) { return create(spec, Priority.NORMAL); }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized TaskSnapshot create(@InfoParam(ParamTag.CONSTRAINT) TaskSpec spec,
            @InfoParam(ParamTag.PRIORITY) Priority priority) {
        TaskException.required(priority, "priority");
        validate(handler(spec), spec);
        if (priority == Priority.FIRST) yieldRunning(schedulingPolicy.preemptFilterForIncoming(spec, false));
        TaskSnapshot task = new TaskSnapshot(store.allocateId(), spec, TaskStatus.QUEUED, 0, 0L);
        return enqueue(task, priority);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized TaskSnapshot edit(@InfoParam(ParamTag.IDENTITY) Long id,
            @InfoParam(ParamTag.CONSTRAINT) TaskSpec replacement) {
        TaskSnapshot task = require(id);
        if (task.status().terminal()) throw new TaskException(TaskException.INVALID_STATE, "Task is complete");
        if (task.spec().getClass() != TaskException.required(replacement, "replacement").getClass())
            throw new TaskException(TaskException.INVALID_ARGUMENT, "Task type cannot change");
        TaskHandler<?> handler = handler(replacement);
        Integer total = validate(handler, replacement);
        if (total <= task.completed()) throw new TaskException(TaskException.INVALID_ARGUMENT, "Edited task must have remaining work");
        if (task.status() == TaskStatus.RUNNING && store.runningIds().stream().filter(other -> !id.equals(other))
                .map(this::require).anyMatch(other -> schedulingPolicy.conflicts(other.spec(), replacement)))
            throw new TaskException(TaskException.INVALID_STATE, "Edited task needs a resource in use by another task");
        edit(handler, task, replacement);
        return store(new TaskSnapshot(id, replacement, task.status(), task.completed(), task.run()));
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    public synchronized Optional<TaskSnapshot> interrupt() { return current().map(task -> interrupt(task.id())); }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    public synchronized TaskSnapshot interrupt(@InfoParam(ParamTag.IDENTITY) Long id) {
        TaskSnapshot task = require(id);
        if (task.status() == TaskStatus.INTERRUPTED) return task;
        if (task.status().terminal()) throw new TaskException(TaskException.INVALID_STATE, "Task is complete");
        if (task.status() == TaskStatus.RUNNING) {
            TaskException.fromModule("interrupt task " + id, () -> handler(task.spec()).interrupt(session, task));
            store.removeRunning(id);
            notifyNoLongerRunning(id);
        } else store.removeReady(id);
        return transition(task, TaskStatus.INTERRUPTED);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    public synchronized void delete(@InfoParam(ParamTag.IDENTITY) Long id) {
        TaskSnapshot task = require(id);
        if (task.status() == TaskStatus.RUNNING) interrupt(id);
        store.removeReady(id);
        discard(id);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    private void discard(@InfoParam(ParamTag.IDENTITY) Long id) {
        store.remove(id);
        if (sessionLifecycle != null) sessionLifecycle.onDeleted(id);
    }

    /** Cancels unfinished tasks, retains their results, and reopens the queue. */
    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    public synchronized List<TaskSnapshot> cancelAll() {
        List.copyOf(store.runningIds()).forEach(this::interrupt);
        var unfinished = store.all().stream().filter(task -> !task.status().terminal()).toList();
        store.clearReady();
        var cancelled = unfinished.stream().map(task -> transition(task, TaskStatus.CANCELLED)).toList();
        unpause();
        return cancelled;
    }

    public synchronized void clear() {
        List.copyOf(store.runningIds()).forEach(this::interrupt);
        store.clearReady();
        for (var task : new ArrayList<>(store.all())) discard(task.id());
        paused = false;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized TaskSnapshot resume(@InfoParam(ParamTag.IDENTITY) Long id) {
        TaskSnapshot task = require(id);
        if (task.status() != TaskStatus.INTERRUPTED) throw new TaskException(TaskException.INVALID_STATE, "Task is not interrupted");
        return enqueue(task, Priority.NORMAL);
    }

    /** Claim the first ready task with available resources, in queue order. */
    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized Optional<TaskSnapshot> startNext() {
        for (var id : store.readyIds()) {
            if (start(id)) return running(id);
        }
        return Optional.empty();
    }

    /** Start this queued task if all its resources are free. */
    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized boolean start(@InfoParam(ParamTag.IDENTITY) Long id) {
        var task = require(id);
        if (paused || task.status() != TaskStatus.QUEUED || store.runningIds().stream()
                .map(this::require).anyMatch(other -> schedulingPolicy.conflicts(other.spec(), task.spec()))) return false;
        if (sessionStartGate != null && !sessionStartGate.mayStart(task)) return false;
        store.removeReady(id);
        store.addRunning(id);
        var running = store(new TaskSnapshot(id, task.spec(), TaskStatus.RUNNING, task.completed(), task.run() + 1));
        if (sessionLifecycle != null) sessionLifecycle.onRunning(running);
        return true;
    }

    /** Report absolute progress using the ticket for the current run; stale runs cannot update a resumed task. */
    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    public synchronized TaskSnapshot progress(@InfoParam(ParamTag.IDENTITY) Long id,
            @InfoParam(ParamTag.IDENTITY) Long run, @InfoParam(ParamTag.PROGRESS) Integer completed) {
        return progress(id, run, completed, false);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    public synchronized TaskSnapshot progress(
            @InfoParam(ParamTag.IDENTITY) Long id,
            @InfoParam(ParamTag.IDENTITY) Long run,
            @InfoParam(ParamTag.PROGRESS) Integer completed, Boolean conditionMet) {
        TaskSnapshot task = require(id);
        if (!store.containsRunning(id) || !task.run().equals(run)) throw new TaskException(TaskException.STALE_RUN, "Stale task run");
        Integer total = TaskException.total(task.spec());
        if (completed == null || completed < task.completed() || completed > total)
            throw new TaskException(TaskException.INVALID_PROGRESS, "Invalid progress");
        TaskStatus status = task.status();
        if (completed.equals(total) || Boolean.TRUE.equals(conditionMet)) {
            status = TaskStatus.COMPLETED;
            store.removeRunning(id);
            notifyNoLongerRunning(id);
        }
        return store(new TaskSnapshot(id, task.spec(), status, completed, run));
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    public synchronized View list() {
        return new View(running(), iterableReady().stream().map(this::require).toList(),
                store.all().stream().filter(t -> t.status() == TaskStatus.INTERRUPTED || t.status().terminal()).toList());
    }

    private TaskSnapshot require(Long id) {
        TaskSnapshot task = store.get(TaskException.required(id, "id")).orElse(null);
        if (task == null) throw new TaskException(TaskException.NOT_FOUND, "Unknown task " + id);
        return task;
    }

    private TaskHandler<?> handler(TaskSpec spec) {
        TaskHandler<?> handler = handlers.get(TaskException.required(spec, "spec").getClass());
        if (handler == null) throw new TaskException(TaskException.HANDLER_MISSING, "No handler for " + spec.getClass().getName());
        return handler;
    }

    private static <S extends TaskSpec> Integer validate(TaskHandler<S> handler, TaskSpec spec) {
        Integer total = TaskException.total(spec);
        var resources = TaskException.required(TaskException.fromModule("reading resources", spec::resources), "resources");
        for (var resource : resources) TaskException.required(resource, "resource");
        TaskException.fromModule("validation", () -> handler.validate(handler.specType().cast(spec)));
        return total;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    private <S extends TaskSpec> void edit(TaskHandler<S> handler,
            @InfoParam(ParamTag.EVIDENCE) TaskSnapshot task,
            @InfoParam(ParamTag.CONSTRAINT) TaskSpec replacement) {
        TaskException.fromModule("edit task " + task.id(), () -> handler.edit(session, task, handler.specType().cast(replacement)));
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    private TaskSnapshot enqueue(@InfoParam(ParamTag.EVIDENCE) TaskSnapshot task,
            @InfoParam(ParamTag.PRIORITY) Priority priority) {
        store.enqueueReady(task.id(), priority == Priority.FIRST);
        return transition(task, TaskStatus.QUEUED);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    private TaskSnapshot transition(@InfoParam(ParamTag.EVIDENCE) TaskSnapshot task,
            @InfoParam(ParamTag.STATUS) TaskStatus status) {
        return store(new TaskSnapshot(task.id(), task.spec(), status, task.completed(), task.run()));
    }

    private TaskSnapshot store(TaskSnapshot task) {
        if (task.status().terminal()) store.remove(task.id());
        store.put(task);
        return task;
    }

    private boolean containsReady(long id) {
        for (var readyId : store.readyIds()) {
            if (readyId == id) return true;
        }
        return false;
    }

    private List<Long> iterableReady() {
        var ids = new ArrayList<Long>();
        store.readyIds().forEach(ids::add);
        return ids;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    private void notifyNoLongerRunning(@InfoParam(ParamTag.IDENTITY) long id) {
        if (sessionLifecycle != null) sessionLifecycle.onNoLongerRunning(id);
    }

}