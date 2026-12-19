package mcbot.aniruf.vision.domain;

import lombok.Data;
import mcbot.platform.api.entity.vision.domain.VisionMarginParam;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

@Data
@EqualsAndHashCode(callSuper = true)
public final class VisionParam extends AnirufParam {
    @InfoParam(ParamTag.CONSTRAINT)
    private final Double maxRange;
    @InfoParam(ParamTag.RANGE)
    private final Float halfHorizontalFov;
    @InfoParam(ParamTag.RANGE)
    private final Float halfVerticalFov;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer maxHits;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer maxBlockHits;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean pickRay;
    /** Optional target cell. Replaces the field scan when present. */
    @InfoParam(ParamTag.REFERENCE)
    private final BlockRef blockTarget;
    @InfoParam(ParamTag.CONSTRAINT)
    private VisionMarginParam margin;
}
