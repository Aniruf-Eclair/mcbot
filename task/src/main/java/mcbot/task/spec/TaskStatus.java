package mcbot.task.spec;

public enum TaskStatus {
    QUEUED, RUNNING, INTERRUPTED, HELD, COMPLETED, BLOCKED, CANCELLED;

    public Boolean terminal() { return this == COMPLETED || this == BLOCKED || this == CANCELLED; }
}