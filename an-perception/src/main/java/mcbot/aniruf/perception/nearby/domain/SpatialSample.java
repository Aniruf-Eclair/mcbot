package mcbot.aniruf.perception.nearby.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
public final class SpatialSample {
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final VecCoords origin;
    @InfoParam(ParamTag.EVIDENCE)
    private final List<EntityLocation> candidates;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean truncated;
    @InfoParam(ParamTag.LIMITATION)
    private final Integer missingPositions;
}
