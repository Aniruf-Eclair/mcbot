package mcbot.platform.api.aniruf.motion.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Input for {@link mcbot.platform.api.aniruf.motion.AnirufMotionAccess#turnBody}. */
@Data
public class AnirufBodyTurnParam extends AnirufParam {
    /** Torso yaw ({@code yBodyRot}) in degrees. */
    @InfoParam(ParamTag.ORIENTATION)
    private float bodyYaw;
}