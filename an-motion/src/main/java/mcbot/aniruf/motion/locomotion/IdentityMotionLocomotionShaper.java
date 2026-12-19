package mcbot.aniruf.motion.locomotion;

import mcbot.aniruf.motion.actuate.domain.MotionLocomotionIntent;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;

/** Pass-through shaper: copies intent fields into {@link AnirufLocomotionParam}. */
public final class IdentityMotionLocomotionShaper implements MotionLocomotionShaper {

    public static final IdentityMotionLocomotionShaper INSTANCE = new IdentityMotionLocomotionShaper();

    private IdentityMotionLocomotionShaper() {}

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    @Override
    public AnirufLocomotionParam shape(@InfoParam(ParamTag.GOAL) MotionLocomotionIntent intent) {
        AnirufLocomotionParam param = new AnirufLocomotionParam();
        param.setSprint(intent.getSprint());
        param.setSneak(intent.getSneak());
        param.setForward(intent.getForward());
        param.setStrafe(intent.getStrafe());
        return param;
    }
}