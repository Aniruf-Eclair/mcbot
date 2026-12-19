package mcbot.platform.api.aniruf.motion.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Outcome of {@link mcbot.platform.api.aniruf.motion.AnirufMotionAccess#jump}. */
@Data
public class AnirufJumpResult extends AnirufResult {
    /** {@code true} when {@code jumpFromGround()} ran (player was on ground). */
    @InfoParam(ParamTag.STATUS)
    private boolean jumped;
}