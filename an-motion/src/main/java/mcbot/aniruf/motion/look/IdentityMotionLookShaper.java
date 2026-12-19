package mcbot.aniruf.motion.look;

import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;

/** Default pass-through from intent yaw / pitch to {@link AnirufLookParam}. */
public final class IdentityMotionLookShaper implements MotionLookShaper {

    public static final IdentityMotionLookShaper INSTANCE = new IdentityMotionLookShaper();

    private IdentityMotionLookShaper() {}

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.INTENTION})
    @Override
    public AnirufLookParam shape(@InfoParam(ParamTag.GOAL) MotionLookIntent intent,
            @InfoParam(ParamTag.STATUS) MotionLookStepState step) {
        AnirufLookParam param = new AnirufLookParam();
        param.setYaw(intent.getYaw());
        param.setPitch(intent.getPitch());
        return param;
    }
}