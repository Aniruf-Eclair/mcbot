package mcbot.aniruf.motion.enums;

import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Ground locomotion pace for world-relative movement offers. */
public enum GroundGait {
    @InfoParam(ParamTag.STATUS)
    SNEAK,
    @InfoParam(ParamTag.STATUS)
    WALK,
    @InfoParam(ParamTag.STATUS)
    SPRINT
}