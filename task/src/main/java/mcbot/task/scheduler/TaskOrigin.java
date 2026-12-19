package mcbot.task.scheduler;

/** Logical enqueue lane for multi-list session scheduling (hook vs MCP behavior vs query). */
public enum TaskOrigin {
    HOOK,
    BEHAVIOR,
    QUERY
}