package mcbot.aniruf.navigation.clearance;

import static mcbot.aniruf.navigation.clearance.DirectionalCorridorSweep.corridorBox;
import static mcbot.aniruf.navigation.clearance.DirectionalCorridorSweep.hazardsAlong;
import static mcbot.aniruf.navigation.clearance.DirectionalCorridorSweep.refinedBlockCollision;
import static mcbot.aniruf.navigation.clearance.DirectionalCorridorSweep.refinedEntityCollision;
import static mcbot.aniruf.navigation.constant.NavigationLimits.JUMP_APEX;
import static mcbot.aniruf.navigation.route.constant.RouteActionLimits.RUNWAY;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.*;
import static mcbot.platform.api.world.terrain.enums.TerrainStatus.LOADED;

import java.util.HashMap;
import java.util.Map;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;

/** Live terrain clearance through platform collision and block reads. */
public final class LiveClearance {
    @InfoParam(ParamTag.SUBJECT)
    private final AnirufRef actor;
    @InfoParam(ParamTag.REFERENCE)
    private final BlockRead blocks;
    @InfoParam(ParamTag.REFERENCE)
    private final WorldCollisionRead collisions;
    @InfoParam(ParamTag.RANGE)
    private final double halfWidth;
    @InfoParam(ParamTag.DISTANCE)
    private final double height;
    @InfoParam(ParamTag.REFERENCE)
    private final Map<BlockRef, BlockSnapshot> checkedBlocks = new HashMap<>();

    public LiveClearance(@InfoParam(ParamTag.SUBJECT) AnirufRef actor, @InfoParam(ParamTag.REFERENCE) BlockRead blocks,
            @InfoParam(ParamTag.REFERENCE) WorldCollisionRead collisions, @InfoParam(ParamTag.RANGE) double halfWidth,
            @InfoParam(ParamTag.DISTANCE) double height) {
        this.actor = actor;
        this.blocks = blocks;
        this.collisions = collisions;
        this.halfWidth = halfWidth;
        this.height = height;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Obstruction stand(@InfoParam(ParamTag.POSITION) Vec3d feet) {
        return check(feet, height, true, false);
    }

    /** Walking sweep with directional hazard filtering and continuous centre support. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Obstruction walk(@InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to) {
        if (hazardsAlong(actor.dimensionKey(), from, to, halfWidth, height, blocks, checkedBlocks)) return HAZARD;
        var reason = check(to, height, true, true);
        if (reason != null) return reason;
        var result = contacts(corridorBox(from, to, halfWidth, height));
        if (result == null || result.getStatus() != LOADED) return UNKNOWN;
        var body = corridorObstruction(from, to, result);
        if (body != null) return body;
        if (result.getSupports() == null) return UNKNOWN;
        var segment = new HorizontalSegment();
        segment.reset(from, to);
        for (var face : result.getSupports()) segment.support(face);
        return segment.firstGap() == null ? null : UNSUPPORTED;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public boolean runway(@InfoParam(ParamTag.POSITION) Vec3d bank, @InfoParam(ParamTag.DIRECTION) Vec3d direction) {
        var end = bank.add(direction.scale(RUNWAY));
        var box = corridorBox(bank, end, halfWidth, height);
        var result = contacts(box);
        if (contactReason(result, true) != null) return false;
        if (hazardsAlong(actor.dimensionKey(), bank, end, halfWidth, height, blocks, checkedBlocks)) return false;
        return GroundSupport.fullBlock(result.getSupports(), bank) && GroundSupport.covers(result.getSupports(), bank, end);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public boolean launchHeadroom(@InfoParam(ParamTag.POSITION) Vec3d feet) {
        return check(feet, height + JUMP_APEX, true, false) == null;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private Obstruction check(@InfoParam(ParamTag.POSITION) Vec3d point, @InfoParam(ParamTag.DISTANCE) double clearance,
            @InfoParam(ParamTag.CONSTRAINT) boolean support, @InfoParam(ParamTag.CONSTRAINT) boolean centerSupport) {
        double x = point.x(), y = point.y(), z = point.z();
        var box = new Box3d(x - halfWidth, y, z - halfWidth, x + halfWidth, y + clearance, z + halfWidth);
        var result = contacts(box);
        var reason = contactReason(result, support);
        if (reason != null) return reason;
        if (centerSupport && !GroundSupport.covers(result.getSupports(), point, point)) return UNSUPPORTED;
        if (hazardsAlong(actor.dimensionKey(), point, point, halfWidth, clearance, blocks, checkedBlocks)) return HAZARD;
        return null;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private Obstruction corridorObstruction(Vec3d from, Vec3d to, CollisionQueryResult result) {
        boolean blockHit = Boolean.TRUE.equals(result.getBlockCollision());
        boolean entityHit = Boolean.TRUE.equals(result.getEntityCollision());
        if (!blockHit && !entityHit) return null;
        var entity = actor.entity();
        Obstruction block = blockHit
                ? refinedBlockCollision(actor.dimensionKey(), from, to, halfWidth, height, collisions, entity) : null;
        Obstruction entityObstruction = entityHit
                ? refinedEntityCollision(actor.dimensionKey(), from, to, halfWidth, height, collisions, entity) : null;
        if (block != null) return block;
        if (entityObstruction != null) return entityObstruction;
        return null;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private CollisionQueryResult contacts(@InfoParam(ParamTag.AREA) Box3d box) {
        var param = new CollisionQueryParam(actor.dimensionKey(), box);
        param.setActor(actor.entity());
        return collisions.query(param);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private static Obstruction contactReason(@InfoParam(ParamTag.RESULT) CollisionQueryResult result,
            @InfoParam(ParamTag.CONSTRAINT) boolean support) {
        if (result == null || result.getStatus() != LOADED || result.getBlockCollision() == null
                || result.getEntityCollision() == null) return UNKNOWN;
        if (result.getBlockCollision()) return BLOCK_CLEARANCE;
        if (result.getEntityCollision()) return ENTITY_CLEARANCE;
        var supports = result.getSupports();
        if (support && supports == null) return UNKNOWN;
        if (support && supports.isEmpty()) return UNSUPPORTED;
        return null;
    }
}