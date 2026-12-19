package mcbot.aniruf.motion.locomotion;

import mcbot.aniruf.motion.actuate.domain.MotionLocomotionIntent;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;

/** Maps gameplay locomotion intent to platform motion params (humanization hooks live here later). */
public interface MotionLocomotionShaper {

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    AnirufLocomotionParam shape(@InfoParam(ParamTag.GOAL) MotionLocomotionIntent intent);
}