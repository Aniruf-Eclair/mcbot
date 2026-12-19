package mcbot.platform.api.aniruf.interact.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

/** One guarded main-hand use. The face is determined by the support and its exact adjacent target. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class AnirufPlacementParam extends AnirufParam {
    @InfoParam(ParamTag.IDENTITY)
    private final String supportId;
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    private final BlockRef target;
    @InfoParam(ParamTag.TYPE)
    private final String itemId;
    @InfoParam(ParamTag.IDENTITY)
    private final Integer hotbarIndex;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer stackCount;
}
