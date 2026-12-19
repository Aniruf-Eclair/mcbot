package mcbot.aniruf.navigation.clearance;

import static mcbot.aniruf.navigation.clearance.ClearanceHazards.isHazard;
import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;

import java.util.HashMap;
import java.util.Map;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/**
 * Corridor along the move tangent expanded by body half-width on the horizontal normal.
 * Unlike an axis-aligned bounding box over the whole segment, blocks only count when the
 * swept capsule touches their column.
 */
public final class DirectionalCorridorSweep {
    private DirectionalCorridorSweep() {}

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static boolean touchesColumn(@InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to,
            @InfoParam(ParamTag.POSITION) int blockX, @InfoParam(ParamTag.POSITION) int blockZ,
            @InfoParam(ParamTag.RANGE) double halfWidth) {
        var column = new Box3d(blockX, from.y() - 1, blockZ, blockX + 1, from.y() + 2, blockZ + 1);
        var segment = new HorizontalSegment();
        segment.reset(from, to);
        return segment.clips(column, halfWidth, halfWidth);
    }

    /** Legacy segment AABB used by execution-time ground sweeps before directional checks. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static Box3d axisAlignedFootprint(@InfoParam(ParamTag.ORIGIN) Vec3d from,
            @InfoParam(ParamTag.DESTINATION) Vec3d to, @InfoParam(ParamTag.RANGE) double halfWidth) {
        return new Box3d(Math.min(from.x(), to.x()) - halfWidth, from.y(), Math.min(from.z(), to.z()) - halfWidth,
                Math.max(from.x(), to.x()) + halfWidth, from.y(), Math.max(from.z(), to.z()) + halfWidth);
    }

    /** Collision query envelope along the segment at a single feet height. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static Box3d corridorBox(@InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to,
            @InfoParam(ParamTag.RANGE) double halfWidth, @InfoParam(ParamTag.DISTANCE) double clearance) {
        double x0 = Math.min(from.x(), to.x()) - halfWidth;
        double x1 = Math.max(from.x(), to.x()) + halfWidth;
        double z0 = Math.min(from.z(), to.z()) - halfWidth;
        double z1 = Math.max(from.z(), to.z()) + halfWidth;
        double bottom = from.y();
        double top = from.y() + clearance;
        double dx = Math.abs(to.x() - from.x());
        double dz = Math.abs(to.z() - from.z());
        if (dx == 0) x0 -= EPSILON;
        if (dz == 0) z0 -= EPSILON;
        return new Box3d(x0, bottom, z0, x1, top, z1);
    }

    /**
     * Scan fluid and damage blocks intersecting the swept corridor, not the whole segment AABB.
     * Returns {@code true} when a hazard block is intersected.
     */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static boolean hazardsAlong(@InfoParam(ParamTag.DIMENSION) String dimension,
            @InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to,
            @InfoParam(ParamTag.RANGE) double halfWidth, @InfoParam(ParamTag.DISTANCE) double clearance,
            @InfoParam(ParamTag.REFERENCE) BlockRead blocks) {
        return hazardsAlong(dimension, from, to, halfWidth, clearance, blocks, new HashMap<>());
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    static boolean hazardsAlong(@InfoParam(ParamTag.DIMENSION) String dimension,
            @InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to,
            @InfoParam(ParamTag.RANGE) double halfWidth, @InfoParam(ParamTag.DISTANCE) double clearance,
            @InfoParam(ParamTag.REFERENCE) BlockRead blocks,
            @InfoParam(ParamTag.EVIDENCE) Map<BlockRef, BlockSnapshot> cache) {
        int minX = (int) Math.floor(Math.min(from.x(), to.x()) - halfWidth);
        int maxX = (int) Math.ceil(Math.max(from.x(), to.x()) + halfWidth);
        int minZ = (int) Math.floor(Math.min(from.z(), to.z()) - halfWidth);
        int maxZ = (int) Math.ceil(Math.max(from.z(), to.z()) + halfWidth);
        int floorY = (int) Math.floor(Math.nextDown(from.y()));
        int topY = (int) Math.ceil(from.y() + clearance);
        for (int columnX = minX; columnX < maxX; columnX++) {
            for (int columnZ = minZ; columnZ < maxZ; columnZ++) {
                if (!touchesColumn(from, to, columnX, columnZ, halfWidth)) continue;
                for (int y = floorY; y < topY; y++) {
                    var ref = new BlockRef(dimension, new Coords(columnX, y, columnZ));
                    var block = cache.computeIfAbsent(ref, blocks::read);
                    if (block == null || block.status() != TerrainStatus.LOADED || block.typeKey() == null) return true;
                    if (isHazard(block.typeKey())) return true;
                }
            }
        }
        return false;
    }

  /**
     * When a corridor AABB reports a block hit, keep only columns the swept capsule truly enters at
     * {@code halfWidth}, not the inflated reject margin used for diagonal grazes.
     */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static Obstruction refinedBlockCollision(
            @InfoParam(ParamTag.DIMENSION) String dimension,
            @InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to,
            @InfoParam(ParamTag.RANGE) double halfWidth, @InfoParam(ParamTag.DISTANCE) double clearance,
            @InfoParam(ParamTag.REFERENCE) WorldCollisionRead collisions,
            @InfoParam(ParamTag.SUBJECT) EntityRef actor) {
        return refinedCollision(dimension, from, to, halfWidth, clearance, collisions, actor, true, false);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static Obstruction refinedEntityCollision(
            @InfoParam(ParamTag.DIMENSION) String dimension,
            @InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to,
            @InfoParam(ParamTag.RANGE) double halfWidth, @InfoParam(ParamTag.DISTANCE) double clearance,
            @InfoParam(ParamTag.REFERENCE) WorldCollisionRead collisions,
            @InfoParam(ParamTag.SUBJECT) EntityRef actor) {
        return refinedCollision(dimension, from, to, halfWidth, clearance, collisions, actor, false, true);
    }

    private static Obstruction refinedCollision(String dimension, Vec3d from, Vec3d to, double halfWidth,
            double clearance, WorldCollisionRead collisions, EntityRef actor, boolean blocks, boolean entities) {
        int minX = (int) Math.floor(Math.min(from.x(), to.x()) - halfWidth);
        int maxX = (int) Math.ceil(Math.max(from.x(), to.x()) + halfWidth);
        int minZ = (int) Math.floor(Math.min(from.z(), to.z()) - halfWidth);
        int maxZ = (int) Math.ceil(Math.max(from.z(), to.z()) + halfWidth);
        for (int columnX = minX; columnX < maxX; columnX++) {
            for (int columnZ = minZ; columnZ < maxZ; columnZ++) {
                if (!touchesColumn(from, to, columnX, columnZ, halfWidth)) continue;
                var segmentBox = corridorBox(from, to, halfWidth, clearance);
                double x0 = Math.max(segmentBox.minX(), columnX);
                double x1 = Math.min(segmentBox.maxX(), columnX + 1);
                double z0 = Math.max(segmentBox.minZ(), columnZ);
                double z1 = Math.min(segmentBox.maxZ(), columnZ + 1);
                if (x0 >= x1 || z0 >= z1) continue;
                var query = new Box3d(x0, segmentBox.minY(), z0, x1, segmentBox.maxY(), z1);
                var result = queryCollisions(dimension, query, collisions, actor);
                if (result == null || result.getStatus() != TerrainStatus.LOADED) return Obstruction.UNKNOWN;
                if (blocks && Boolean.TRUE.equals(result.getBlockCollision())) return Obstruction.BLOCK_CLEARANCE;
                if (entities && Boolean.TRUE.equals(result.getEntityCollision())) {
                    return Obstruction.ENTITY_CLEARANCE;
                }
            }
        }
        return null;
    }

    private static CollisionQueryResult queryCollisions(String dimension, Box3d box, WorldCollisionRead collisions,
            EntityRef actor) {
        var param = new CollisionQueryParam(dimension, box);
        if (actor != null) param.setActor(actor);
        return collisions.query(param);
    }

}