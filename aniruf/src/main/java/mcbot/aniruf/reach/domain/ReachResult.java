package mcbot.aniruf.reach.domain;

import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.interact.domain.InteractBlockFace;

@Data
@EqualsAndHashCode(callSuper = true)
public final class ReachResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.POSITION)
    private final VecCoords eye;
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    private final BlockRef target;
    /** True when at least one sampled face was visible within the requested distance. */
    @InfoParam(ParamTag.REACHABILITY)
    private final boolean reachable;
    /** Nearest visible sample, or null when no sample was found. */
    @InfoParam(ParamTag.DISTANCE)
    private final Double distance;
    @InfoParam(ParamTag.POSITION)
    private final Map<InteractBlockFace, VecCoords> faces;
}
