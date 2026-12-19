package mcbot.agent.memory.constant;

public final class ImpressionLimits {
    private ImpressionLimits() {}

    public static final int MAX_IMPRESSIONS = 4096;
    public static final int MAX_SOURCES = 16;
    public static final int MAX_TEXT_CHARS = 2048;
    public static final int MAX_REGION_CHARS = 128;
    public static final int MAX_REASON_CHARS = 512;
    public static final int MAX_ID_CHARS = 128;
    public static final long DEFAULT_VERIFICATION_FRESH_MS = 300_000L;
}