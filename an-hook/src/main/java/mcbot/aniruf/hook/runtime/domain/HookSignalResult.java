package mcbot.aniruf.hook.runtime.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Published hook signal payload; no evaluation logic. */
@Data
@EqualsAndHashCode(callSuper = true)
public class HookSignalResult extends AnirufResult {
    @InfoParam(ParamTag.IDENTITY)
    private String hookId;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private Long sampleTick;
    @InfoParam(ParamTag.IDENTITY)
    private Long sequence;
    @InfoParam(ParamTag.DIMENSION)
    private String dimensionKey;
}