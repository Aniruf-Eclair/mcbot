package mcbot.aniruf.motion.look;

import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;

/** Maps gameplay look intent to platform look params (easing / humanization hooks live here). */
public interface MotionLookShaper {

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.INTENTION})
    AnirufLookParam shape(@InfoParam(ParamTag.GOAL) MotionLookIntent intent,
            @InfoParam(ParamTag.STATUS) MotionLookStepState step);
}