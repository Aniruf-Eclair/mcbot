package mcbot.aniruf.motion.look;

import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;

/**
 * Stateful look shaper that eases toward {@link MotionLookIntent} targets using {@link LookTurn}.
 *
 * <p>Hold one instance per controlled entity (or per gaze session). Call
 * {@link #beginIncrementalStep(Object, int, MotionStepFrame)} once per action tick before
 * {@link mcbot.aniruf.motion.actuate.MotionActuation#applyLook} so frame gaps and entity swaps reset
 * turn profile. Select caps via {@link GazeProfile#COMBAT}, {@link GazeProfile#SOFT}, or
 * {@link GazeProfile#SOCIAL}.
 */
public final class LookTurnMotionShaper implements MotionLookShaper {

    private final LookTurn lookTurn;

    public LookTurnMotionShaper(GazeProfile profile) {
        this(profile.lookTurn());
    }

    public LookTurnMotionShaper(LookTurn lookTurn) {
        this.lookTurn = lookTurn;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public void beginIncrementalStep(@InfoParam(ParamTag.SUBJECT) Object entity, int entityAge,
            @InfoParam(ParamTag.CURRENT) MotionStepFrame frame) {
        lookTurn.beginIncrementalStep(entity, entityAge, frame);
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public void clearIncrementalHistory() {
        lookTurn.clearIncrementalHistory();
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.INTENTION})
    @Override
    public AnirufLookParam shape(@InfoParam(ParamTag.GOAL) MotionLookIntent intent,
            @InfoParam(ParamTag.STATUS) MotionLookStepState step) {
        LookTurn.Step advanced = lookTurn.advanceSeconds(
                step.currentYaw(),
                step.currentPitch(),
                intent.getYaw(),
                intent.getPitch(),
                step.deltaSeconds());
        AnirufLookParam param = new AnirufLookParam();
        param.setYaw(advanced.yaw());
        param.setPitch(advanced.pitch());
        return param;
    }
}