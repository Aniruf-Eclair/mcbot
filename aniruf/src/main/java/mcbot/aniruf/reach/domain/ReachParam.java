package mcbot.aniruf.reach.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

@Data
@EqualsAndHashCode(callSuper = true)
public final class ReachParam extends AnirufParam {
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    private final BlockRef target;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Double maxRange;
}
