package mcbot.task.scheduler;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.task.TaskException;
import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskSpec;

/** Hook and behavior share action claims. The parallel query lane owns no resources. */
public final class SessionTaskCoordinator {
    private record TaskBinding(TaskOrigin origin, TaskQueue queue) {}

    private final PrioritizedTaskResourceClaimer claimer;
    private final Map<TaskOrigin, TaskQueue> queues = new EnumMap<>(TaskOrigin.class);
    private final Map<TaskOrigin, TaskScheduler> schedulers = new EnumMap<>(TaskOrigin.class);
    private final Map<Long, TaskBinding> ownerBindings = new HashMap<>();
    private final Map<TaskQueue, Map<Long, Long>> queueTaskToOwner = new HashMap<>();
    private final AtomicLong nextOwner = new AtomicLong(1L);

    public SessionTaskCoordinator(List<TaskHandler<?>> handlers) {
        this.claimer = new PrioritizedTaskResourceClaimer(this::preemptByOwner);
        initQueues(handlers);
    }

    public SessionTaskCoordinator(PrioritizedTaskResourceClaimer claimer, List<TaskHandler<?>> handlers) {
        this.claimer = claimer;
        initQueues(handlers);
    }

    public PrioritizedTaskResourceClaimer claimer() {
        return claimer;
    }

    public TaskQueue queue(TaskOrigin origin) {
        return queues.get(origin);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    public Map<TaskOrigin, TaskQueue.View> list() {
        var views = new EnumMap<TaskOrigin, TaskQueue.View>(TaskOrigin.class);
        for (var origin : TaskOrigin.values()) {
            var queue = queues.get(origin);
            views.put(origin, queue == null ? emptyQueueView() : queue.list());
        }
        return views;
    }

    private static TaskQueue.View emptyQueueView() {
        return new TaskQueue.View(List.of(), List.of(), List.of());
    }

    public TaskScheduler scheduler(TaskOrigin origin) {
        return schedulers.get(origin);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public TaskSnapshot create(@InfoParam(ParamTag.SOURCE) TaskOrigin origin,
            @InfoParam(ParamTag.CONSTRAINT) TaskSpec spec) {
        return create(origin, spec, TaskQueue.Priority.NORMAL, TaskEnqueueAttributes.of(origin));
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public TaskSnapshot create(
            @InfoParam(ParamTag.SOURCE)
            TaskOrigin origin,
                    @InfoParam(ParamTag.CONSTRAINT) TaskSpec spec,
                    @InfoParam(ParamTag.PRIORITY) TaskQueue.Priority priority,
                    @InfoParam(ParamTag.CONSTRAINT) TaskEnqueueAttributes attributes) {
        var queue = queue(origin);
        if (origin == TaskOrigin.QUERY) {
            if (!TaskException.required(spec, "spec").resources().isEmpty()) {
                throw new TaskException(TaskException.INVALID_ARGUMENT, "Queries cannot reserve action resources");
            }
            return queue.create(spec, priority);
        }
        var snapshot = queue.create(spec, priority);
        long owner = nextOwner.getAndIncrement();
        queueTaskToOwner.computeIfAbsent(queue, ignored -> new HashMap<>()).put(snapshot.id(), owner);
        var attrs = attributes == null ? TaskEnqueueAttributes.of(origin) : attributes;
        claimer.register(owner, attrs, snapshot);
        ownerBindings.put(owner, new TaskBinding(origin, queue));
        return snapshot;
    }

    private Map<Long, Long> owners(TaskOrigin origin) {
        return queueTaskToOwner.getOrDefault(queue(origin), Map.of());
    }

    public long ownerFor(TaskOrigin origin, long taskId) {
        return owners(origin).getOrDefault(taskId, taskId);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    public void beginTick() {
        claimer.beginTick();
        for (var scheduler : schedulers.values()) scheduler.beginTick();
    }

    private void initQueues(List<TaskHandler<?>> handlers) {
        var factory = new TaskQueueFactory(handlers, TaskSchedulingPolicy.BY_RESOURCE);
        for (var origin : TaskOrigin.values()) {
            if (origin == TaskOrigin.QUERY) {
                var queries = new TaskQueueFactory(handlers, TaskSchedulingPolicy.PARALLEL).create("query");
                queues.put(origin, queries);
                schedulers.put(origin, new TaskScheduler(queries, (resource, id) -> false, resource -> false));
                continue;
            }
            var queue = factory.create(origin.name().toLowerCase(), laneGate(origin), lifecycleFor(origin));
            queues.put(origin, queue);
            schedulers.put(
                    origin,
                    new TaskScheduler(
                            queue,
                            (resource, taskId) -> {
                                if (taskId == null) return true;
                                var owner = owners(origin).get(taskId);
                                return owner != null && claimer.canUseResource(resource, owner);
                            },
                            resource -> false,
                            claimsFor(origin)));
        }
    }

    /** A late local id may match a live owner in another queue. Only forward registered claims. */
    private TaskResourceClaimer claimsFor(TaskOrigin origin) {
        return new TaskResourceClaimer() {
            @Override
            public boolean tryClaim(Set<String> resources, long taskId, Runnable onSuccess) {
                var owner = owners(origin).get(taskId);
                return owner != null && claimer.tryClaim(resources, owner, onSuccess);
            }

            @Override
            public void release(long taskId) {
                var owner = owners(origin).get(taskId);
                if (owner != null) claimer.release(owner);
            }
        };
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    private void preemptByOwner(long sessionOwner) {
        var binding = ownerBindings.get(sessionOwner);
        if (binding == null) return;
        binding.queue.yieldRunning(task -> Long.valueOf(sessionOwner).equals(owners(binding.origin).get(task.id())));
    }

    private TaskSessionStartGate laneGate(TaskOrigin origin) {
        return candidate -> {
            var owner = owners(origin).get(candidate.id());
            return owner == null || claimer.mayStartAs(owner, candidate);
        };
    }

    private TaskSessionLifecycle lifecycleFor(TaskOrigin origin) {
        return new TaskSessionLifecycle() {
            @InfoMethod({MethodTag.TASK, MethodTag.EVENT})
            @Override
            public void onRunning(@InfoParam(ParamTag.EVIDENCE) TaskSnapshot task) {
                var owner = owners(origin).get(task.id());
                if (owner != null) claimer.onRunningDeclared(owner, task);
            }

            @InfoMethod({MethodTag.TASK, MethodTag.EVENT})
            @Override
            public void onNoLongerRunning(@InfoParam(ParamTag.IDENTITY) long taskId) {
                var owner = owners(origin).get(taskId);
                if (owner != null) claimer.onStopped(owner);
            }

            @InfoMethod({MethodTag.TASK, MethodTag.EVENT})
            @Override
            public void onDeleted(@InfoParam(ParamTag.IDENTITY) long taskId) {
                var registered = owners(origin);
                var owner = registered.get(taskId);
                if (owner == null) return;
                // Resolve the local id while its session mapping still exists.
                scheduler(origin).release(taskId);
                registered.remove(taskId);
                ownerBindings.remove(owner);
                claimer.unregister(owner);
            }
        };
    }
}