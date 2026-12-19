package mcbot.aniruf.motion.look;

import lombok.AllArgsConstructor;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Per-call view pose and timing for {@link MotionLookShaper}. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor
public class MotionLookStepState {
    private static final float DEFAULT_DELTA_SECONDS = 1f / 20f;

    @InfoParam(ParamTag.ORIENTATION)
    float currentYaw;
    @InfoParam(ParamTag.ORIENTATION)
    float currentPitch;
    @InfoParam(ParamTag.DURATION)
    float deltaSeconds;

    public MotionLookStepState(@InfoParam(ParamTag.ORIENTATION) float currentYaw,
            @InfoParam(ParamTag.ORIENTATION) float currentPitch) {
        this(currentYaw, currentPitch, DEFAULT_DELTA_SECONDS);
    }

    /** Ignored by pass-through shapers; satisfies overloads that require a step state. */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public static MotionLookStepState unused() {
        return new MotionLookStepState(0f, 0f);
    }
}