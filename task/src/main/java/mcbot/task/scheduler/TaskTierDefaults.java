package mcbot.task.scheduler;

/** Default tier component of effective priority before per-task urgency is applied. */
public final class TaskTierDefaults {
    public static final int HOOK = 100;
    public static final int BEHAVIOR = 50;
    public static final int QUERY = 10;

    private TaskTierDefaults() {}

    public static int tierFor(TaskOrigin origin) {
        return switch (origin) {
            case HOOK -> HOOK;
            case BEHAVIOR -> BEHAVIOR;
            case QUERY -> QUERY;
        };
    }
}