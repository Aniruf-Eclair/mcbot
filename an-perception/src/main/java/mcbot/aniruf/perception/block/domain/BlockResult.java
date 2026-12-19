package mcbot.aniruf.perception.block.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;

@Data
@EqualsAndHashCode(callSuper = true)
public final class BlockResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.SUBJECT)
    private final BlockView block;
    @InfoParam(ParamTag.VISIBILITY)
    private final Visibility visibility;
    @InfoParam({ParamTag.POSITION, ParamTag.EVIDENCE})
    private final VisionBlockHit hit;
}
