package mcbot.aniruf.perception.environment.domain;

import java.util.List;
import lombok.Data;
import mcbot.aniruf.perception.block.domain.BlockView;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.environment.domain.ClimateResult;

/** Detached, first-hit evidence. Unavailable rays have no row, a known miss has no block. */
@Data
public final class LandscapeSnapshot {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long endTick;
    @InfoParam(ParamTag.EVIDENCE)
    private final ClimateResult climate;
    @InfoParam(ParamTag.POSITION)
    private final Double feetY;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Ray> rays;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer unknownRays;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean truncated;

    @Data
    public static final class Ray {
        @InfoParam(ParamTag.DIRECTION)
        private final Integer azimuth;
        @InfoParam(ParamTag.ORIENTATION)
        private final Double elevation;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.POSITION)
        private final VecCoords point;
        @InfoParam(ParamTag.DIRECTION)
        private final InteractBlockFace face;
        @InfoParam(ParamTag.EVIDENCE)
        private final BlockView block;
        @InfoParam(ParamTag.TYPE)
        private final String piece;
    }
}
