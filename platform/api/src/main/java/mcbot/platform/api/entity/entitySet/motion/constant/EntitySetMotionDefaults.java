package mcbot.platform.api.entity.entitySet.motion.constant;

/** R0 heuristics for {@link mcbot.platform.api.entity.entitySet.motion.EntitySetMotionAnalyzer}. */
public final class EntitySetMotionDefaults {
    private EntitySetMotionDefaults() {}

    /** Ring buffer capacity and minimum samples before history-based kinds are emitted. */
    public static final int HISTORY_WINDOW_TICKS = 20;

    /** Minimum stored center samples required before {@code CYCLIC} / {@code OSCILLATING} detection. */
    public static final int MIN_HISTORY_SAMPLES = 4;

    /** Sum of center path segment lengths divided by net displacement (loop-like motion). */
    public static final double PATH_TO_NET_RATIO_CYCLIC_MIN = 2.5;

    /** Max axis variance share of total variance (1D back-forth along dominant axis). */
    public static final double OSCILLATION_VARIANCE_DOMINANCE_MIN = 0.65;

    /** Min sign changes of center delta projected on {@link EntitySetMotionDescriptor.EntitySetMotionDominantAxis}. */
    public static final int OSCILLATION_VELOCITY_SIGN_FLIP_MIN = 2;

    /** {@link mcbot.platform.api.entity.entitySet.motion.domain.EntitySetMotionKind#HETEROGENEOUS_HEADING} threshold. */
    public static final double HEADING_DISPERSION_THRESHOLD = 0.35;

    /** At most this many distinct blocks for {@code CONFINED_MULTI_BLOCK}. */
    public static final int MAX_BLOCKS_CONFINED_MULTI = 4;

    /** Skip heading unit vectors when speed is below this (matches tracking direction floor). */
    public static final double VELOCITY_MIN_FOR_HEADING = 0.05;

    private static final double NET_DISPLACEMENT_EPSILON = 0.05;

    public static double netDisplacementEpsilon() {
        return NET_DISPLACEMENT_EPSILON;
    }
}