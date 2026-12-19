package mcbot.task.scheduler;

import java.util.function.Predicate;

import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskSpec;

/** Queue-level rules for resource conflicts and priority preemption. */
public enum TaskSchedulingPolicy {
    /** At most one running task; priority-first work preempts every running task. */
    SERIAL {
        @Override
        public boolean conflicts(TaskSpec left, TaskSpec right) {
            return true;
        }

        @Override
        public Predicate<TaskSnapshot> preemptFilterForIncoming(TaskSpec incoming, boolean explicitPreempt) {
            return ignored -> true;
        }
    },
    /** Conditional parallel runs based on declared resources (legacy default). */
    BY_RESOURCE {
        @Override
        public boolean conflicts(TaskSpec left, TaskSpec right) {
            return TaskResourceConflicts.conflicts(left, right);
        }

        @Override
        public Predicate<TaskSnapshot> preemptFilterForIncoming(TaskSpec incoming, boolean explicitPreempt) {
            return other -> TaskResourceConflicts.conflicts(other.spec(), incoming);
        }
    },
    /** Runs do not block each other on resource overlap; first priority only reorders the ready queue unless preempt is explicit. */
    PARALLEL {
        @Override
        public boolean conflicts(TaskSpec left, TaskSpec right) {
            return false;
        }

        @Override
        public Predicate<TaskSnapshot> preemptFilterForIncoming(TaskSpec incoming, boolean explicitPreempt) {
            if (!explicitPreempt) return ignored -> false;
            return other -> TaskResourceConflicts.conflicts(other.spec(), incoming);
        }
    };

    public abstract boolean conflicts(TaskSpec left, TaskSpec right);

    /**
     * @param explicitPreempt {@code true} for {@link TaskQueue#moveFirst(Long, Boolean)} with preempt,
     *     {@code false} for {@link TaskQueue#create(TaskSpec, TaskQueue.Priority)} with {@link TaskQueue.Priority#FIRST}.
     */
    public abstract Predicate<TaskSnapshot> preemptFilterForIncoming(TaskSpec incoming, boolean explicitPreempt);
}