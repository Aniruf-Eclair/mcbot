package mcbot.platform.api.entity.vision.constant;

/** Server-thread work bounds for a single query. */
public final class VisionLimits {
    private VisionLimits() {}

    public static final int MAX_RANGE = 128;
    public static final int MAX_ENTITY_CANDIDATES = 1024;
    public static final int MAX_ENTITY_HITS = 512;
    public static final int MAX_BLOCK_HITS = 512;
    public static final int HORIZONTAL_STEPS = 48;
    public static final int VERTICAL_STEPS = 24;
}
