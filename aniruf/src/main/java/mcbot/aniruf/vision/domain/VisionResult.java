package mcbot.aniruf.vision.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;

@Data
@EqualsAndHashCode(callSuper = true)
public final class VisionResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.EVIDENCE)
    private final VisionQueryResult observation;
    /** Some entity visibility probes were skipped because the ray budget ran out. */
    @InfoParam(ParamTag.TRUNCATED)
    private final boolean entityRaysTruncated;
}
