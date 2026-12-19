package mcbot.aniruf.perception.scene.domain;

import java.util.List;
import lombok.Data;
import mcbot.aniruf.perception.block.domain.BlockResult;
import mcbot.aniruf.perception.drop.domain.DropResult;
import mcbot.aniruf.perception.environment.domain.EnvironmentResult;
import mcbot.aniruf.perception.nearby.domain.NearbyResult;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Detached data only. Never includes the live samplers or their ports. */
@Data
public final class SceneSnapshot {
    @InfoParam(ParamTag.VISIBILITY)
    private final VisibleResult visible;
    @InfoParam(ParamTag.RESULT)
    private final NearbyResult nearby;
    @InfoParam(ParamTag.SUBJECT)
    private final BlockResult block;
    @InfoParam(ParamTag.RESULT)
    private final DropResult drop;
    @InfoParam(ParamTag.RESULT)
    private final List<NearbyResult> groupSamples;
    @InfoParam(ParamTag.RESULT)
    private final EnvironmentResult environment;
    @InfoParam(ParamTag.LIMITATION)
    private final boolean scannedEntities;
    @InfoParam(ParamTag.LIMITATION)
    private final boolean scannedBlocks;
}
