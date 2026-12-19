package mcbot.attention.algorithm.domain;

import lombok.Data;
import mcbot.attention.algorithm.enums.FocusPriority;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Detached last positive observation. Threat is never remembered. */
@Data
public final class Sighting implements BasicResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long tick;
    @InfoParam(ParamTag.TYPE)
    private final String type;
    @InfoParam(ParamTag.PRIORITY)
    private final FocusPriority change;
}
