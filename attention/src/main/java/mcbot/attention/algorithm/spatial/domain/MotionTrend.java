package mcbot.attention.algorithm.spatial.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** A measured transition and a separately optional, fixed-camera world displacement. */
@Data
public final class MotionTrend implements BasicResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long worldTick;
    @InfoParam({ParamTag.CURRENT, ParamTag.DELTA})
    private final String change;
    @InfoParam({ParamTag.EXPECTED, ParamTag.DELTA})
    private final Vec3d displacement;
}
