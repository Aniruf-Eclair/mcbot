package mcbot.aniruf.perception.constant;

public final class PerceptionLimits {
    /** Keep each sphere and its detail reads in one request slice, so entity handles cannot age. */
    public static final int MAX_CANDIDATES = 128;

    private PerceptionLimits() {}
}
