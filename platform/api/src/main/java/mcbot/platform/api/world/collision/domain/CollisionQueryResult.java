package mcbot.platform.api.world.collision.domain;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/**
 * Collision and support facts are null unless LOADED. A touching face is not a collision.
 * Supports are the block shape boxes with the highest top in [minY - supportDepth, minY]
 * overlapping the query footprint with positive area. Empty means no such surface.
 */
@Data
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class CollisionQueryResult extends AnirufResult {
    @InfoParam(ParamTag.STATUS)
    private TerrainStatus status;
    @InfoParam(ParamTag.OBSTRUCTION)
    private Boolean blockCollision;
    /** Native collidable entities intersecting the box, excluding the actor. */
    @InfoParam(ParamTag.OBSTRUCTION)
    private Boolean entityCollision;
    @InfoParam(ParamTag.AREA)
    private List<Box3d> supports;
}
