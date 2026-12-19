package mcbot.aniruf.interact.domain;

import java.util.Collection;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

/** Hotbar slot and use construction for one placement attempt. */
@Data
@EqualsAndHashCode(callSuper = true)
public class BlockPlacementSelectParam extends AnirufParam {
    @InfoParam(ParamTag.REFERENCE)
    private BlockRef support;
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    private BlockRef target;
    @InfoParam(ParamTag.IDENTITY)
    private String supportId;
    @InfoParam(ParamTag.CONSTRAINT)
    private Collection<String> allowedItemIds;
    @InfoParam(ParamTag.STATUS)
    private boolean preferLowerHotbarIndex;
}