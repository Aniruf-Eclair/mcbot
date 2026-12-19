package mcbot.platform.api.aniruf.motion.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Input for {@link mcbot.platform.api.aniruf.motion.AnirufMotionAccess#look}. */
@Data
public class AnirufLookParam extends AnirufParam {
    /** Horizontal head yaw in degrees. */
    @InfoParam(ParamTag.ORIENTATION)
    private float yaw;

    /** Vertical look pitch in degrees. */
    @InfoParam(ParamTag.ORIENTATION)
    private float pitch;
}