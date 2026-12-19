package mcbot.platform.api.world.collision;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;
import mcbot.platform.api.world.collision.domain.CollisionShapeParam;
import mcbot.platform.api.world.collision.domain.CollisionShapeResult;

/**
 * Native block geometry on the server thread. A supplied actor must resolve in the
 * queried dimension and supplies its current pose, equipment and motion to shape
 * evaluation. A missing actor argument requests context-free shapes.
 */
public interface WorldCollisionRead {
    /** All boxes of a block's collision shape, in world coordinates, without rounding. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    CollisionShapeResult shape(@InfoParam(ParamTag.GOAL) CollisionShapeParam param);

    /**
     * Tests positive-volume intersection and vertical support. The entire box and
     * probe must be within the build height and world border. If an adjacent chunk
     * needed for protruding shapes is unavailable the result is also UNLOADED.
     */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    CollisionQueryResult query(@InfoParam(ParamTag.GOAL) CollisionQueryParam param);
}
