package mcbot.aniruf.perception.visible.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Null half-angles disable their axis filter. Null or zero hits skip the corresponding scan. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class VisibleParam extends AnirufParam {
    @InfoParam(ParamTag.CONSTRAINT)
    private final Double maxRange;
    @InfoParam(ParamTag.RANGE)
    private final Float halfHorizontalFov;
    @InfoParam(ParamTag.RANGE)
    private final Float halfVerticalFov;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer maxEntities;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer maxBlocks;
}
