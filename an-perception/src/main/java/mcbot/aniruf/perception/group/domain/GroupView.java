package mcbot.aniruf.perception.group.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.entitySet.domain.EntitySet;
import mcbot.platform.api.entity.entitySet.motion.domain.EntitySetMotionDescriptor;

@Data
public final class GroupView {
    @InfoParam(ParamTag.GROUP)
    private final EntitySet group;
    @InfoParam(ParamTag.VELOCITY)
    private final EntitySetMotionDescriptor motion;
}
