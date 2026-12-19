package mcbot.attention.append.domain;

import static mcbot.common.information.enums.ParamTag.*;

import lombok.Data;
import lombok.ToString;
import mcbot.attention.append.enums.ObservationChannel;
import mcbot.attention.information.domain.Appearance;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;

@Data
@ToString(onlyExplicitlyIncluded = true)
public final class ObservationMemory implements BasicResult {
    @InfoParam(SAMPLE_TICK)
    private final Long tick;
    @InfoParam(SOURCE)
    private final ObservationChannel channel;
    @InfoParam(CATEGORY)
    private final Appearance.Category category;
    @InfoParam(DISTANCE)
    private final Double distance;
    @InfoParam(STATUS)
    private boolean sharedAsTarget;
    @InfoParam(STATUS)
    private boolean sharedAsThreat;
}
