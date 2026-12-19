package mcbot.aniruf.perception.drop.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Truncated if the candidate cap or the requested item limit left candidates unexamined. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class DropResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final VecCoords origin;
    @InfoParam(ParamTag.COLLECTION)
    private final List<DropView> drops;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean truncated;
    @InfoParam(ParamTag.LIMITATION)
    private final Integer missingPositions;
}
