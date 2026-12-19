package mcbot.platform.api.aniruf.motion.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Input for {@link mcbot.platform.api.aniruf.motion.AnirufMotionAccess#applyLocomotion}. */
@Data
public class AnirufLocomotionParam extends AnirufParam {
    /** {@code null} = do not change sprint state. */
    @InfoParam(ParamTag.STATUS)
    private Boolean sprint;

    /** {@code null} = do not change sneak (shift) state. */
    @InfoParam(ParamTag.STATUS)
    private Boolean sneak;

    /** Forward intent, typically in {@code [-1, 1]} (positive = forward). */
    @InfoParam(ParamTag.DIRECTION)
    private double forward;

    /** Strafe intent, typically in {@code [-1, 1]} (positive = left in vanilla keybind convention). */
    @InfoParam(ParamTag.DIRECTION)
    private double strafe;
}