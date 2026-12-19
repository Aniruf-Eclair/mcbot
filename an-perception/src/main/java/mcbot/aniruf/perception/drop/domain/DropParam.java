package mcbot.aniruf.perception.drop.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Limit counts item entities, not stacks of individual items or other nearby entities. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class DropParam extends AnirufParam {
    @InfoParam(ParamTag.RANGE)
    private final Double radius;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer limit;
}
