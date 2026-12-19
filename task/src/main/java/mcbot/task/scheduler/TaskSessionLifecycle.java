package mcbot.task.scheduler;

import mcbot.task.spec.TaskSnapshot;

/** Tracks session ownership independently of individual runs. */
public interface TaskSessionLifecycle {

    void onRunning(TaskSnapshot task);

    void onNoLongerRunning(long taskId);

    /** Only deletion or clearing the queue discards the task's identity. */
    default void onDeleted(long taskId) {}
}