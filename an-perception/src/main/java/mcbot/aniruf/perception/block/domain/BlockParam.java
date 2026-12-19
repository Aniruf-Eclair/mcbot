package mcbot.aniruf.perception.block.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

/** Null maxRange selects inspection only. Otherwise probe the target faces from the bound eye. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class BlockParam extends AnirufParam {
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    private final BlockRef target;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Double maxRange;
    @InfoParam(ParamTag.RANGE)
    private final Float halfHorizontalFov;
    @InfoParam(ParamTag.RANGE)
    private final Float halfVerticalFov;
}
