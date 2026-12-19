package mcbot.aniruf.motion.actuate.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Ground walk input with a fixed world heading and independent view. */
@Data
@EqualsAndHashCode(callSuper = false)
public class MotionWorldWalkParam extends AnirufParam {
    /** World heading in Minecraft yaw degrees: zero points along +Z, and +90 along -X. */
    @InfoParam(ParamTag.ORIENTATION)
    private Double headingDeg;

    /** Movement magnitude in [0, 1]. Zero is a brake frame. */
    @InfoParam({ParamTag.DIRECTION, ParamTag.QUANTITY})
    private Double magnitude = 0.0;
}
