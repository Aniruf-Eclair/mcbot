package mcbot.attention.visual.domain;

import java.util.List;
import lombok.Data;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Both the observation clock conversion and the immutable history come from the validation tick. */
@Data
public final class VisualTiming implements BasicResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long observationTime;
    @InfoParam(ParamTag.EVIDENCE)
    private final List<ObservedFrame> history;
}
