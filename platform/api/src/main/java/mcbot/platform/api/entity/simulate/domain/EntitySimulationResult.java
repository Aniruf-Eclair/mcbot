package mcbot.platform.api.entity.simulate.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.simulate.EntitySimulation;

/** Outcome of {@link EntitySimulation#forward}; {@code before} and {@code after} are sampled on the server thread. */
@Data
@AllArgsConstructor
public class EntitySimulationResult implements BasicResult {
    @InfoParam(ParamTag.PREVIOUS)
    @NonNull EntitySnapshot before;
    @InfoParam(ParamTag.CURRENT)
    @NonNull EntitySnapshot after;
    @InfoParam(ParamTag.QUANTITY)
    int ticksApplied;
}