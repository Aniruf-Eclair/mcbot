package mcbot.aniruf.perception.environment.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.aniruf.perception.block.domain.BlockView;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** The central column of the actual pose. Cells may coincide on partial blocks or in short poses. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class EnvironmentResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.POSITION)
    private final BlockView belowFeet;
    @InfoParam(ParamTag.POSITION)
    private final BlockView feet;
    @InfoParam(ParamTag.POSITION)
    private final BlockView head;
    @InfoParam({ParamTag.POSITION, ParamTag.EVIDENCE})
    private final BlockView overhead;
}
