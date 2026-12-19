package mcbot.platform.api.world.collision.domain;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** Null boxes indicate unknown geometry. A loaded non-colliding block has an empty list. */
@Data
@AllArgsConstructor
@RequiredArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class CollisionShapeResult extends AnirufResult {
    @InfoParam(ParamTag.STATUS)
    private final TerrainStatus status;
    @InfoParam(ParamTag.AREA)
    private final List<Box3d> boxes;
    /** Only stable geometry can be reused under a current terrain revision. */
    @InfoParam(ParamTag.STATUS)
    private boolean stable;
}
