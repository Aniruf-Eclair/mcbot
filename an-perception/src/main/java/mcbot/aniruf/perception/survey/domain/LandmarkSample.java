package mcbot.aniruf.perception.survey.domain;

import lombok.Data;
import mcbot.aniruf.perception.block.domain.BlockView;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

/** One inspected cell and the evidence for it, from a single vision frame. */
@Data
public final class LandmarkSample {
    @InfoParam(ParamTag.EVIDENCE)
    private final BlockView block;
    @InfoParam(ParamTag.EVIDENCE)
    private final Hit hit;

    @Data
    public static final class Hit {
        @InfoParam(ParamTag.REFERENCE)
        private final BlockRef ref;
        @InfoParam(ParamTag.POSITION)
        private final VecCoords point;
        @InfoParam(ParamTag.DIRECTION)
        private final RelativeDirection direction;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.VISIBILITY)
        private final boolean front;
    }
}
