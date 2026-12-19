package mcbot.platform.api.aniruf.activity.constant;

/** Lifecycle of one activity request on the bound body. */
public enum AnirufActivityPhase {
    WAITING,
    ACTIVE,
    SUCCEEDED,
    FAILED,
    CANCELLED
}