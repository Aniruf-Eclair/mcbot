package mcbot.forge.world.raycast;

import java.util.Optional;
import java.util.function.Supplier;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.exception.ForgeException;
import mcbot.forge.world.terrain.ForgeLoadedTerrain;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ForgeWorldRaycastRead implements WorldRaycastRead {
    private final Supplier<MinecraftServer> server;

    public ForgeWorldRaycastRead(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @Override
    public RaycastResult cast(@InfoParam(ParamTag.GOAL) RaycastParam param) {
        ServerLevel level = ForgeLoadedTerrain.level(server, param.getDimensionKey());
        if (level == null) {
            throw ForgeException.invalidState("Unknown dimension: " + param.getDimensionKey());
        }
        Entity observer = null;
        if (param.getObserver() != null) {
            if (!param.getDimensionKey().equals(param.getObserver().dimensionKey())) {
                throw ForgeException.invalidArgument("Ray observer must be in the query dimension");
            }
            observer = level.getEntity(param.getObserver().uuid());
            if (observer == null) throw ForgeException.invalidState("Missing ray observer");
        }
        Vec3 from = toVec3(param.getFrom());
        Vec3 end = resolveEnd(param, from);
        if (end.distanceToSqr(from) < 1.0e-12) return miss(param.getFrom());

        RaycastResult first = clipBlocks(level, observer, param, from, end);
        if (!param.isHitEntities()) return first;
        // Compare actual entry points. ProjectileUtil's Level overload returns the entity position.
        Vec3 limit = first.kind() == RaycastHitKind.MISS ? end : toVec3(first.hitPos());
        AABB search = new AABB(from, limit).inflate(1.0);
        for (Entity candidate : level.getEntities(observer, search, Entity::isPickable)) {
            AABB bounds = candidate.getBoundingBox().inflate(candidate.getPickRadius());
            Vec3 point = bounds.contains(from) ? from : bounds.clip(from, limit).orElse(null);
            if (point == null) continue;
            double distance = from.distanceTo(point);
            if (first.kind() != RaycastHitKind.MISS && distance >= first.distance()) continue;
            first = new RaycastResult(RaycastHitKind.ENTITY, vecCoords(point), distance,
                    Optional.empty(), Optional.of(ForgeEntityRefs.entityRef(candidate)));
        }
        return first;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static Vec3 resolveEnd(@InfoParam(ParamTag.GOAL) RaycastParam param,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3 from) {
        VecCoords to = param.getTo();
        VecCoords direction = param.getDirection();
        if (to != null && direction != null) {
            throw ForgeException.invalidArgument("Specify either to or direction, not both");
        }
        if (to != null) return toVec3(to);
        if (direction == null) {
            throw ForgeException.invalidArgument("Either to or direction is required");
        }
        double maxRange = param.getMaxRange();
        if (!Double.isFinite(maxRange) || maxRange <= 0.0) {
            throw ForgeException.invalidArgument("maxRange must be finite and positive when using direction");
        }
        Vec3 dir = toVec3(direction);
        double len = dir.length();
        if (!Double.isFinite(len) || len < 1.0e-8) {
            throw ForgeException.invalidArgument("direction must be finite and non-zero");
        }
        return from.add(dir.scale(maxRange / len));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static RaycastResult clipBlocks(
            ServerLevel level, @InfoParam(ParamTag.SUBJECT) Entity observer,
                    @InfoParam(ParamTag.GOAL) RaycastParam param,
                    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3 from,
                    @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3 end) {
        if (!param.isHitBlocks() && !param.isHitFluids()) return miss(param.getFrom());
        ClipContext context = new ClipContext(from, end, ClipContext.Block.OUTLINE,
                param.isHitFluids() ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE, observer);
        return clipBlocks(ForgeLoadedTerrain.of(level), param, context);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    static RaycastResult clipBlocks(ForgeLoadedTerrain terrain,
            @InfoParam(ParamTag.GOAL) RaycastParam param, ClipContext context) {
        Vec3 from = context.getFrom();
        Vec3 end = context.getTo();
        return BlockGetter.traverseBlocks(from, end, context, (clip, pos) -> {
            BlockState state = terrain.getBlockState(pos);
            RaycastResult hit = terrain.incomplete() ? null : clipCell(terrain, param, clip, pos, state);
            // A dynamic shape can consult an unloaded neighbor even when this cell is loaded.
            // Discard both provisional hits and provisional misses at the affected cell boundary.
            if (!terrain.incomplete()) return hit;
            AABB cell = new AABB(pos);
            // Native AABB.clip excludes both endpoints, even for a cell touched at the ray end.
            Vec3 entry = cell.clip(from, end).orElse(cell.distanceToSqr(from) == 0 ? from : end);
            return new RaycastResult(RaycastHitKind.UNLOADED, vecCoords(entry), from.distanceTo(entry),
                    Optional.empty(), Optional.empty());
        }, ignored -> miss(param.getFrom()));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static RaycastResult clipCell(
            BlockGetter level,
                    @InfoParam(ParamTag.GOAL) RaycastParam param, ClipContext clip,
                    @InfoParam(ParamTag.POSITION) BlockPos pos,
                    @InfoParam(ParamTag.STATUS) BlockState state) {
        Vec3 from = clip.getFrom();
        Vec3 end = clip.getTo();
        BlockHitResult hit = param.isHitBlocks()
                ? level.clipWithInteractionOverride(from, end, pos, clip.getBlockShape(state, level, pos), state)
                : null;
        RaycastHitKind kind = RaycastHitKind.BLOCK;
        if (param.isHitFluids()) {
            BlockHitResult fluid = clip.getFluidShape(state.getFluidState(), level, pos).clip(from, end, pos);
            if (fluid != null && (hit == null ||
                    from.distanceToSqr(fluid.getLocation()) < from.distanceToSqr(hit.getLocation()))) {
                hit = fluid;
                kind = RaycastHitKind.FLUID;
            }
        }
        if (hit == null) return null;
        BlockRef block = new BlockRef(param.getDimensionKey(), new Coords(pos.getX(), pos.getY(), pos.getZ()));
        return new RaycastResult(kind, vecCoords(hit.getLocation()), from.distanceTo(hit.getLocation()),
                Optional.of(block), Optional.empty(), Optional.of(InteractBlockFace.valueOf(hit.getDirection().name())),
                kind == RaycastHitKind.BLOCK ? state.hasBlockEntity() : null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static RaycastResult miss(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords from) {
        return new RaycastResult(RaycastHitKind.MISS, from, 0.0, Optional.empty(), Optional.empty());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static Vec3 toVec3(@InfoParam(ParamTag.POSITION) VecCoords c) {
        return new Vec3(c.x(), c.y(), c.z());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static VecCoords vecCoords(@InfoParam(ParamTag.POSITION) Vec3 v) {
        return new VecCoords(v.x, v.y, v.z);
    }
}
