package mcbot.aniruf.collision.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

@Data
@EqualsAndHashCode(callSuper = true)
public final class CollisionResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam(ParamTag.AREA)
    private final Box3d bounds;
    /** Only LOADED permits conclusions about collision or support. */
    @InfoParam(ParamTag.STATUS)
    private final TerrainStatus status;
    @InfoParam(ParamTag.OBSTRUCTION)
    private final Boolean blockCollision;
    @InfoParam(ParamTag.OBSTRUCTION)
    private final Boolean entityCollision;
    @InfoParam(ParamTag.AREA)
    private final List<Box3d> supports;
}
