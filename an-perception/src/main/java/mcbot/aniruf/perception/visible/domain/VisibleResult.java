package mcbot.aniruf.perception.visible.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;

/** Positive samples only. Candidate caps, sparse rays and unknown terrain can hide other hits. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class VisibleResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.EVIDENCE)
    private final VisionQueryResult observation;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean entityLimitReached;
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean blockLimitReached;
    /** Missing hits may be caused by incomplete line-of-sight checks, even below the hit limit. */
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean entityRaysTruncated;
}
