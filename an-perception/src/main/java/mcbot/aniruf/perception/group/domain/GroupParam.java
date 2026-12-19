package mcbot.aniruf.perception.group.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** One sample by default. Request more samples for motion patterns within this query only. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class GroupParam extends AnirufParam {
    @InfoParam(ParamTag.GOAL)
    private final NearbyParam nearby;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer sampleCount;
}
