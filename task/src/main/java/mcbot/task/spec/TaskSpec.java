package mcbot.task.spec;

import java.util.Set;

/** Implement as an immutable value object. Total is the number of work units. */
public interface TaskSpec {
    Integer total();

    /**
     * Resources reserved together for one run. Default is {@link TaskResources#EXCLUSIVE_SET}
     * (legacy exclusive: conflicts with all other work). An empty set means no resource claims.
     */
    default Set<String> resources() { return TaskResources.EXCLUSIVE_SET; }

    /** Resources that queued work must not acquire while this task is held. */
    default Set<String> blockedResourcesWhileHeld() { return Set.of(); }

    /** The resource blocking this run, or null while all declared resources are reserved for this task. */
    default String waitingForResource() { return null; }

    /** During recovery, the run can lend resources it still declares but is not actively using. */
    default boolean isRecovering() { return false; }
}