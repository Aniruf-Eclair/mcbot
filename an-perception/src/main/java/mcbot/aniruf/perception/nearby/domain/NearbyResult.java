package mcbot.aniruf.perception.nearby.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Truncation includes the loader candidate bound. Candidates without positions cannot pass the sphere test. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class NearbyResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final VecCoords origin;
    @InfoParam(ParamTag.ORIENTATION)
    private final Float yaw;
    @InfoParam(ParamTag.ORIENTATION)
    private final Float pitch;
    @InfoParam(ParamTag.SUBJECT)
    private final List<NearbyEntityView> entities;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean truncated;
    @InfoParam(ParamTag.LIMITATION)
    private final Integer missingPositions;
}
