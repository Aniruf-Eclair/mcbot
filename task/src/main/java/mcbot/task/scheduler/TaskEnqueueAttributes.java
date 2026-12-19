package mcbot.task.scheduler;

/**
 * Per-task metadata for cross-queue arbitration. {@link TaskQueue.Priority#FIRST} remains
 * the within-queue strong preempt; cross-queue ordering uses {@link #effectivePriority()}.
 */
public record TaskEnqueueAttributes(TaskOrigin origin, int urgency) {
    public static TaskEnqueueAttributes of(TaskOrigin origin) {
        return new TaskEnqueueAttributes(origin, 0);
    }

    public int tier() {
        return TaskTierDefaults.tierFor(origin);
    }

    /** Tier plus optional agent urgency (MCP may raise this to preempt hook-tier work). */
    public int effectivePriority() {
        return tier() + urgency;
    }
}