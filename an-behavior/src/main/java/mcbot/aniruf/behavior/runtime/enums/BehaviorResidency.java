package mcbot.aniruf.behavior.runtime.enums;

/** How a behavior job shares the runtime task queue and session driver. */
public enum BehaviorResidency {
    /** Persists in the behavior queue and may be preempted or yielded. */
    QUEUED,
    /** Runs only while no other job holds the runtime and the session driver is free. */
    OPPORTUNISTIC
}