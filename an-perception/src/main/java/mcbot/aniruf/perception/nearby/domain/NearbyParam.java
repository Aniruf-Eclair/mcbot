package mcbot.aniruf.perception.nearby.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Nearest entities in a sphere around the observer position, including non-pickable entities. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class NearbyParam extends AnirufParam {
    @InfoParam(ParamTag.RANGE)
    private final Double radius;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer limit;
}
