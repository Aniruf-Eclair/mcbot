package mcbot.aniruf.motion.actuate.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.aniruf.motion.enums.GroundGait;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** World-relative ground move with an explicit sneak / walk / sprint gait. */
@Data
@EqualsAndHashCode(callSuper = false)
public class MotionWorldMoveParam extends AnirufParam {
    @InfoParam(ParamTag.ORIENTATION)
    private Double headingDeg;

    @InfoParam({ParamTag.DIRECTION, ParamTag.QUANTITY})
    private Double magnitude = 0.0;

    @InfoParam(ParamTag.STATUS)
    private GroundGait gait = GroundGait.WALK;
}