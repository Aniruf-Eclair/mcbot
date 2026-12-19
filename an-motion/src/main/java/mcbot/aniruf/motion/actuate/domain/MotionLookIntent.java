package mcbot.aniruf.motion.actuate.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** High-level look intent (yaw / pitch) before platform {@code AnirufLookParam} mapping. */
@Data
@EqualsAndHashCode(callSuper = false)
public class MotionLookIntent extends AnirufParam {
    /** Horizontal head yaw in degrees. */
    @InfoParam(ParamTag.ORIENTATION)
    private float yaw;

    /** Vertical look pitch in degrees. */
    @InfoParam(ParamTag.ORIENTATION)
    private float pitch;
}