package mcbot.aniruf.posture.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;

@Data
@EqualsAndHashCode(callSuper = true)
public final class PostureResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.EVIDENCE)
    private final EntityGeometryView geometry;
    /** Present only when motion was requested. Includes position, velocity, view and medium flags. */
    @InfoParam(ParamTag.EVIDENCE)
    private final EntitySnapshot snapshot;
}
