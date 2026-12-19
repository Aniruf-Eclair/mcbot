package mcbot.platform.api.world.collision.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NonNull;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;

@Data
@EqualsAndHashCode(callSuper = true)
public class CollisionShapeParam extends AnirufParam {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull private BlockRef block;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private EntityRef actor;
}
