package mcbot.platform.api.aniruf.motion.constant;

/**
 * Documentation-only hints for locomotion params. Not a runtime keybind API.
 */
public final class AnirufMotionDefaults {

    private AnirufMotionDefaults() {}

    /** Typical range for {@link mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam} forward/strafe intent. */
    public static final double FORWARD_STRAFE_INTENT_MIN = -1.0;

    public static final double FORWARD_STRAFE_INTENT_MAX = 1.0;

    /**
     * R0 Forge {@code applyLocomotion} horizontal step scales vanilla movement speed attribute by this factor when
     * applying {@code setDeltaMovement} (see forge javadoc). Prefer vanilla travel inputs when a loader exposes them.
     */
    public static final double LOCOMOTION_DELTA_SPEED_FACTOR = 1.0;
}