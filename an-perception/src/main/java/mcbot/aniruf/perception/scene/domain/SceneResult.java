package mcbot.aniruf.perception.scene.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.aniruf.perception.block.domain.BlockResult;
import mcbot.aniruf.perception.drop.domain.DropResult;
import mcbot.aniruf.perception.environment.domain.EnvironmentResult;
import mcbot.aniruf.perception.group.domain.GroupResult;
import mcbot.aniruf.perception.nearby.domain.NearbyResult;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Original observations with sample ticks, plus a deduplicated index of their evidence. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class SceneResult extends AnirufResult {
    @InfoParam(ParamTag.VISIBILITY)
    private final VisibleResult visible;
    @InfoParam(ParamTag.RESULT)
    private final NearbyResult nearby;
    @InfoParam(ParamTag.SUBJECT)
    private final BlockResult block;
    @InfoParam(ParamTag.RESULT)
    private final DropResult drop;
    @InfoParam(ParamTag.GROUP)
    private final GroupResult group;
    @InfoParam(ParamTag.RESULT)
    private final EnvironmentResult environment;
    @InfoParam(ParamTag.SUBJECT)
    private final List<SceneEntityView> entities;
    @InfoParam(ParamTag.SUBJECT)
    private final List<SceneBlockView> blocks;
}
