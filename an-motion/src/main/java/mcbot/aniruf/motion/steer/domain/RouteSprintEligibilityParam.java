package mcbot.aniruf.motion.steer.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Facts required to decide whether route steering may request sprint gait. */
@Data
@EqualsAndHashCode(callSuper = true)
public class RouteSprintEligibilityParam extends AnirufParam {
    @InfoParam(ParamTag.STATUS)
    private boolean bodyCanSprint;
    @InfoParam(ParamTag.STATUS)
    private boolean clearanceClear;
    @InfoParam(ParamTag.STATUS)
    private boolean headingWithinLimit;
    @InfoParam(ParamTag.ORIENTATION)
    private float yawErrorDeg;
    @InfoParam(ParamTag.RANGE)
    private float maxYawErrorDeg;
}