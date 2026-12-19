package mcbot.platform.api.interact.domain;

import java.util.Optional;
import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;

/** Input for {@link mcbot.platform.api.interact.EntityInteractAccess#use}. */
@Data
public class EntityUseParam {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    Optional<BlockRef> block = Optional.empty();
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    Optional<EntityRef> entity = Optional.empty();
    /** When block-targeted: hit face for {@code BlockHitResult}; empty defaults to {@link InteractBlockFace#UP} in Forge. */
    @InfoParam(ParamTag.DIRECTION)
    Optional<InteractBlockFace> blockFace = Optional.empty();
    @InfoParam(ParamTag.STATUS)
    boolean mainHand;
}