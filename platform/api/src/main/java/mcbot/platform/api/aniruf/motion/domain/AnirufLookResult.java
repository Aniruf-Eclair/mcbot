package mcbot.platform.api.aniruf.motion.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Outcome of {@link mcbot.platform.api.aniruf.motion.AnirufMotionAccess#look}. */
@Data
public class AnirufLookResult extends AnirufResult {
    @InfoParam(ParamTag.ORIENTATION)
    private float yaw;
    @InfoParam(ParamTag.ORIENTATION)
    private float pitch;
}