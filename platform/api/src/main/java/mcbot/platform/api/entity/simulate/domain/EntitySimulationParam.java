package mcbot.platform.api.entity.simulate.domain;

import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** Input for one in-world forward roll of an entity over {@code tickCount} server ticks. */
@Data
public class EntitySimulationParam implements BasicParam {
    @InfoParam(ParamTag.REFERENCE)
    @NonNull EntityRef ref;
    @InfoParam(ParamTag.QUANTITY)
    int tickCount;
}