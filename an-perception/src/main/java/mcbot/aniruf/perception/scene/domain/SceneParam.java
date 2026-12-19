package mcbot.aniruf.perception.scene.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.aniruf.perception.block.domain.BlockParam;
import mcbot.aniruf.perception.drop.domain.DropParam;
import mcbot.aniruf.perception.environment.domain.EnvironmentParam;
import mcbot.aniruf.perception.group.domain.GroupParam;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.perception.visible.domain.VisibleParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Select observations with non-null subrequests. Each subrequest keeps its own limits. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class SceneParam extends AnirufParam {
    @InfoParam(ParamTag.VISIBILITY)
    private final VisibleParam visible;
    @InfoParam(ParamTag.GOAL)
    private final NearbyParam nearby;
    @InfoParam(ParamTag.SUBJECT)
    private final BlockParam block;
    @InfoParam(ParamTag.GOAL)
    private final DropParam drop;
    @InfoParam(ParamTag.GROUP)
    private final GroupParam group;
    @InfoParam(ParamTag.GOAL)
    private final EnvironmentParam environment;
}
