package mcbot.aniruf.hook.runtime.constant;

public final class StatusSamplingLimits {
    public static final int SUBMIT_INTERVAL_TICKS = 5;
    public static final int MAX_IN_FLIGHT_AGE_TICKS = 10;
    public static final int MAX_SAMPLE_AGE_TICKS = 10;
    public static final int FAILURE_BACKOFF_TICKS = 5;

    private StatusSamplingLimits() {}
}