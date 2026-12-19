package mcbot.platform.api.entity.entitySet.motion.domain;

/** Special motion pattern flags for one tracked {@link mcbot.platform.api.entity.entitySet.domain.EntitySet}. */
public enum EntitySetMotionKind {
    NONE,
    CYCLIC,
    OSCILLATING,
    CONFINED_SINGLE_BLOCK,
    CONFINED_MULTI_BLOCK,
    HETEROGENEOUS_HEADING
}