package mcbot.aniruf.motion.look;

import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Monotonic action-step identity for incremental look interpolation (replaces legacy entity action frames). */
@Value
@Accessors(fluent = true)
public class MotionStepFrame {
    @InfoParam(ParamTag.IDENTITY)
    long sequence;
}