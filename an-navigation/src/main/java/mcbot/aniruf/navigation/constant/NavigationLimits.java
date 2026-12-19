package mcbot.aniruf.navigation.constant;

public final class NavigationLimits {
    public static final double EPSILON = 1.0e-7;
    public static final double STEP_HEIGHT = 0.6;
    public static final double JUMP_HEIGHT = 1;
    public static final double JUMP_APEX = 1.25;
    public static final int MAX_DROP = 3;
    public static final int MAX_RADIUS = 16;
    /** Extra blocks around a leg span when sizing one sample. */
    public static final int DETOUR_MARGIN = 2;
    public static final int MAX_VERTICAL_RADIUS = 12;
    public static final int MAX_CELLS = 16_384;
    public static final int MAX_EXPANDED = 8_192;
    public static final int MAX_TARGETS = 128;
    // Across the whole query frame. A cold 35x35 square takes 103 ticks without any idle time.
    public static final int COLUMNS_PER_SLICE = 12;
    public static final int IDLE_COLUMNS = 48;
    public static final int CACHED_COLUMNS_PER_SLICE = 96;
    public static final int MAX_CACHED_COLUMNS = 2048;
    public static final int PREFETCH_VERTICAL_RADIUS = 3;
    public static final int ROUTE_MARGIN = 5;
    public static final int PROBE_EXPANSIONS = 256;

    private NavigationLimits() {}
}
