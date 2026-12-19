package mcbot.aniruf.navigation.terrain.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** Logical cells covered per request, including the halo. Reads shared in a frame count once per request. */
@Data
public final class Sampling {
    @InfoParam(ParamTag.DIMENSION)
    private final String dimension;
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final Vec3d start;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long firstTick;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long lastTick;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer cells;
    @InfoParam(ParamTag.LIMITATION)
    private final Integer unknownCells;
}
