package mcbot.attention.wake.constant;

/** Bounded wake-layer limits. All queue and state work stays within these defaults. */
public final class WakeLimits {
    /** Maximum signals waiting between {@code emit} and the server-thread tick. */
    public static final int QUEUE_CAPACITY = 256;
    /** Maximum active proposals kept by the state machine between drain ticks. */
    public static final int MAX_ACTIVE_PROPOSALS = 64;
    /** Source cooldown used when {@code @Wake#cooldownTicks()} is 0; 0 disables source cooldown. */
    public static final int DEFAULT_COOLDOWN_TICKS = 0;
    /** Proposal lifetime in ticks when the source TTL is 0 and the signal carries no expiry. */
    public static final int DEFAULT_TTL_TICKS = 40;
    /** Maximum evidence string length retained on a proposal; longer values are truncated. */
    public static final int MAX_EVIDENCE_LENGTH = 512;

    private WakeLimits() {}
}
