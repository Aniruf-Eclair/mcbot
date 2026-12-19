package mcbot.task.spec;

import mcbot.task.TaskException;

/** One handler per immutable spec type. Hooks run synchronously on the caller's thread and must not mutate the queue. */
public interface TaskHandler<S extends TaskSpec> {
    Class<S> specType();

    default void validate(S spec) {}

    /** The default accepts queued/interrupted edits. A module can support live edits. */
    default void edit(String session, TaskSnapshot task, S replacement) {
        if (task.status() == TaskStatus.RUNNING) throw new TaskException(TaskException.INVALID_STATE, "Task is running");
    }

    /** Return after releasing resources. A task without external resources needs no cleanup. */
    default void interrupt(String session, TaskSnapshot task) {}
}