package mcbot.aniruf.perception.threat.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;

@Data
@EqualsAndHashCode(callSuper = true)
public final class ThreatParam extends AnirufParam {
    @InfoParam(ParamTag.REFERENCE)
    private final AnirufRef binding;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long tick;
    @InfoParam(ParamTag.EVIDENCE)
    private final VisionQueryResult vision;
}
