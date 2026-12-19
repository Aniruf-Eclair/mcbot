package mcbot.forge.world.collision;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.forge.exception.ForgeException;
import mcbot.forge.world.terrain.ForgeLoadedTerrain;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;
import mcbot.platform.api.world.collision.domain.CollisionShapeParam;
import mcbot.platform.api.world.collision.domain.CollisionShapeResult;
import mcbot.platform.api.world.terrain.TerrainVolumes;
import mcbot.platform.api.world.terrain.constant.TerrainLimits;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class ForgeWorldCollisionRead implements WorldCollisionRead {
    private final Supplier<MinecraftServer> server;

    public ForgeWorldCollisionRead(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    @Override
    public CollisionShapeResult shape(@InfoParam(ParamTag.GOAL) CollisionShapeParam param) {
        var block = param.getBlock();
        ServerLevel level = ForgeLoadedTerrain.level(server, block.dimensionKey());
        if (level == null) return new CollisionShapeResult(TerrainStatus.UNKNOWN_DIMENSION, null);
        var coords = block.block();
        var pos = new BlockPos(coords.x(), coords.y(), coords.z());
        return shape(ForgeLoadedTerrain.of(level), pos, context(actor(level, param.getActor())));
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    static CollisionShapeResult shape(ForgeLoadedTerrain terrain,
            @InfoParam(ParamTag.POSITION) BlockPos pos, CollisionContext context) {
        var status = terrain.status(pos);
        if (status != TerrainStatus.LOADED) return new CollisionShapeResult(status, null);
        List<Box3d> boxes = new ArrayList<>();
        var state = terrain.getBlockState(pos);
        state.getCollisionShape(terrain, pos, context)
                .move(pos.getX(), pos.getY(), pos.getZ())
                .forAllBoxes((x, y, z, maxX, maxY, maxZ) -> boxes.add(new Box3d(x, y, z, maxX, maxY, maxZ)));
        if (terrain.incomplete()) return new CollisionShapeResult(TerrainStatus.UNLOADED, null);
        // LiquidBlock consults the actor even without the dynamicShape property. Unknown
        // mod implementations can use arbitrary entity or world facts, so opt out too.
        var block = state.getBlock();
        boolean stable = block.getClass().getPackage() == Block.class.getPackage()
                && !block.hasDynamicShape() && !state.hasBlockEntity()
                && !(block instanceof LiquidBlock) && !(block instanceof LightBlock);
        return new CollisionShapeResult(TerrainStatus.LOADED, List.copyOf(boxes), stable);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    @Override
    public CollisionQueryResult query(@InfoParam(ParamTag.GOAL) CollisionQueryParam param) {
        var box = param.getBox();
        if (TerrainVolumes.cellCount(box, param.getSupportDepth()) == 0) {
            throw ForgeException.invalidArgument("Expected a finite positive box and non-negative probe spanning at most "
                    + TerrainLimits.MAX_CELLS + " cells");
        }
        ServerLevel level = ForgeLoadedTerrain.level(server, param.getDimensionKey());
        if (level == null) return unavailable(TerrainStatus.UNKNOWN_DIMENSION);
        Entity actor = actor(level, param.getActor());
        var result = blocks(ForgeLoadedTerrain.of(level), param, context(actor));
        if (result.getStatus() == TerrainStatus.LOADED) {
            var bounds = new AABB(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
            // The native candidate lookup inflates the AABB. Exclude face-only contacts.
            result.setEntityCollision(level.getEntityCollisions(actor, bounds).stream()
                    .anyMatch(shape -> shape.bounds().intersects(bounds)));
        }
        return result;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    static CollisionQueryResult blocks(ForgeLoadedTerrain terrain,
            @InfoParam(ParamTag.GOAL) CollisionQueryParam param, CollisionContext context) {
        Box3d box = param.getBox();
        double depth = param.getSupportDepth();
        if (!terrain.contains(box, depth)) return unavailable(TerrainStatus.OUT_OF_BOUNDS);
        var scan = new Contacts(box, depth);
        // Include neighboring cells for shapes that extend beyond their block (fences,
        // walls, moving pistons). At an integral probe bottom include the row below it.
        var lower = BlockPos.containing(box.minX(), Math.nextDown(box.minY() - depth), box.minZ()).offset(-1, -1, -1);
        var upper = BlockPos.containing(Math.ceil(box.maxX()), Math.ceil(box.maxY()), Math.ceil(box.maxZ()));
        for (BlockPos pos : BlockPos.betweenClosed(lower, upper)) {
            var state = terrain.getBlockState(pos);
            if (terrain.incomplete()) return unavailable(TerrainStatus.UNLOADED);
            var shape = state.getCollisionShape(terrain, pos, context);
            if (terrain.incomplete()) return unavailable(TerrainStatus.UNLOADED);
            if (!shape.isEmpty()) {
                shape.move(pos.getX(), pos.getY(), pos.getZ()).forAllBoxes(scan::include);
            }
        }
        return new CollisionQueryResult(TerrainStatus.LOADED, scan.collision, null, List.copyOf(scan.supports));
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private static CollisionQueryResult unavailable(@InfoParam(ParamTag.STATUS) TerrainStatus status) {
        return new CollisionQueryResult(status, null, null, null);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private static Entity actor(ServerLevel level, @InfoParam(ParamTag.REFERENCE) EntityRef ref) {
        if (ref == null) return null;
        if (!ref.dimensionKey().equals(level.dimension().location().toString())) {
            throw ForgeException.invalidArgument("Collision actor belongs to another dimension");
        }
        Entity entity = level.getEntity(ref.uuid());
        if (entity == null) throw ForgeException.invalidState("Unknown collision actor: " + ref.uuid());
        return entity;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private static CollisionContext context(@InfoParam(ParamTag.SUBJECT) Entity actor) {
        return actor == null ? CollisionContext.empty() : CollisionContext.of(actor);
    }

    private static final class Contacts {
        @InfoParam(ParamTag.AREA)
        private final Box3d box;
        @InfoParam(ParamTag.AREA)
        private final List<Box3d> supports = new ArrayList<>();
        private double highest;
        @InfoParam(ParamTag.OBSTRUCTION)
        private boolean collision;

        Contacts(@InfoParam(ParamTag.AREA) Box3d box, @InfoParam(ParamTag.DISTANCE) double depth) {
            this.box = box;
            highest = box.minY() - depth;
        }

        @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
        void include(
                @InfoParam(ParamTag.POSITION) double x,
                @InfoParam(ParamTag.POSITION) double y,
                @InfoParam(ParamTag.POSITION) double z,
                @InfoParam(ParamTag.POSITION) double maxX,
                @InfoParam(ParamTag.POSITION) double maxY,
                @InfoParam(ParamTag.POSITION) double maxZ) {
            if (x >= box.maxX() || maxX <= box.minX() || z >= box.maxZ() || maxZ <= box.minZ()) return;
            if (maxY > box.minY() && y < box.maxY()) collision = true;
            if (maxY > box.minY() || maxY < highest) return;
            if (maxY > highest) {
                supports.clear();
                highest = maxY;
            }
            supports.add(new Box3d(x, y, z, maxX, maxY, maxZ));
        }
    }
}
