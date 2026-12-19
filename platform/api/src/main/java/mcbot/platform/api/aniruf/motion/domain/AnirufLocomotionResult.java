package mcbot.platform.api.aniruf.motion.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Outcome of {@link mcbot.platform.api.aniruf.motion.AnirufMotionAccess#applyLocomotion}. */
@Data
public class AnirufLocomotionResult extends AnirufResult {
    /** Sprint state after this call. */
    @InfoParam(ParamTag.STATUS)
    private boolean sprinting;

    /** Sneak/shift state after this call. */
    @InfoParam(ParamTag.STATUS)
    private boolean sneaking;

    /** {@code true} when forward/strafe intent produced a horizontal movement step. */
    @InfoParam(ParamTag.STATUS)
    private boolean movementApplied;
}