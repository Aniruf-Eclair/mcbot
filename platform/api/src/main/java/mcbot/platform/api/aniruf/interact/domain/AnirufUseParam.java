package mcbot.platform.api.aniruf.interact.domain;

import java.util.Optional;
import lombok.Data;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;

/** Input for {@link mcbot.platform.api.aniruf.interact.AnirufInteractAccess#use}. */
@Data
public class AnirufUseParam extends AnirufParam {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    Optional<BlockRef> block = Optional.empty();
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    Optional<EntityRef> entity = Optional.empty();
    @InfoParam(ParamTag.STATUS)
    boolean mainHand;
    /** When present, reject any use except the specified placement against block. */
    @InfoParam(ParamTag.GOAL)
    AnirufPlacementParam placement;
}