package mcbot.task.scheduler;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import mcbot.task.TaskException;
import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSpec;

public final class TaskQueueFactory {
    private final Map<Class<? extends TaskSpec>, TaskHandler<?>> handlers;
    private final Supplier<TaskList> taskListSupplier;
    private final TaskSchedulingPolicy schedulingPolicy;

    public TaskQueueFactory(List<TaskHandler<?>> handlers) {
        this(handlers, DefaultTaskList::new);
    }

    public TaskQueueFactory(List<TaskHandler<?>> handlers, TaskSchedulingPolicy schedulingPolicy) {
        this(handlers, DefaultTaskList::new, schedulingPolicy);
    }

    public TaskQueueFactory(List<TaskHandler<?>> handlers, Supplier<TaskList> taskListSupplier) {
        this(handlers, taskListSupplier, TaskSchedulingPolicy.BY_RESOURCE);
    }

    public TaskQueueFactory(List<TaskHandler<?>> handlers, Supplier<TaskList> taskListSupplier,
                            TaskSchedulingPolicy schedulingPolicy) {
        Map<Class<? extends TaskSpec>, TaskHandler<?>> registry = new HashMap<>();
        for (TaskHandler<?> handler : TaskException.required(handlers, "handlers")) {
            TaskException.required(handler, "handler");
            var type = TaskException.required(TaskException.fromModule("registration", handler::specType), "specType");
            if (registry.putIfAbsent(type, handler) != null)
                throw new TaskException(TaskException.DUPLICATE_HANDLER, "Multiple handlers for " + type.getName());
        }
        this.handlers = Map.copyOf(registry);
        this.taskListSupplier = TaskException.required(taskListSupplier, "taskListSupplier");
        this.schedulingPolicy = TaskException.required(schedulingPolicy, "schedulingPolicy");
    }

    /**
     * Keep the returned instance for the lifetime of one session.
     * Inject a custom {@link TaskList} via {@link #TaskQueueFactory(List, Supplier)} to change storage or ordering.
     */
    public TaskQueue create(String session) {
        return new TaskQueue(TaskException.required(session, "session"), handlers, taskListSupplier.get(), schedulingPolicy);
    }

    public TaskQueue create(String session, TaskSessionStartGate sessionStartGate, TaskSessionLifecycle sessionLifecycle) {
        return new TaskQueue(
                TaskException.required(session, "session"),
                handlers,
                taskListSupplier.get(),
                schedulingPolicy,
                sessionStartGate,
                sessionLifecycle);
    }
}