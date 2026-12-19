package mcbot.aniruf.behavior.runtime.enums;

/** Per-frame advancement outcome returned by a {@link mcbot.aniruf.behavior.runtime.BehaviorJob}. */
public enum BehaviorTickStatus {
    RUNNING,
    SUCCEEDED,
    BLOCKED
}