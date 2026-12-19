package mcbot.aniruf.vision.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;

/** Only this slice's hits and actual ray counts. The grid offset may also skip duplicate directions. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class VisionSliceResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.EVIDENCE)
    private final VisionQueryResult observation;
    @InfoParam(ParamTag.PROGRESS)
    private final Integer nextOffset;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer blockRays;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer entityRays;
    @InfoParam(ParamTag.STATUS)
    private final boolean blockComplete;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean entityRaysTruncated;
}
