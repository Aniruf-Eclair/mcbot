package mcbot.forge.world.terrain;

import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.world.terrain.domain.WorldBounds;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * A single read's bounded view. Dynamic shapes may themselves consult neighboring
 * blocks, so pass this to the state rather than giving it a chunk-loading level.
 */
public final class ForgeLoadedTerrain implements BlockGetter {
    @FunctionalInterface
    interface Chunks {
        @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
        BlockGetter loaded(@InfoParam(ParamTag.POSITION) int chunkX, @InfoParam(ParamTag.POSITION) int chunkZ);
    }

    @InfoParam(ParamTag.AREA)
    private final WorldBounds bounds;
    @InfoParam(ParamTag.AREA)
    private final Chunks chunks;
    private boolean incomplete;
    @InfoParam(ParamTag.POSITION)
    private int lastX = Integer.MIN_VALUE;
    @InfoParam(ParamTag.POSITION)
    private int lastZ;
    private BlockGetter lastChunk;

    ForgeLoadedTerrain(@InfoParam(ParamTag.AREA) WorldBounds bounds, @InfoParam(ParamTag.AREA) Chunks chunks) {
        this.bounds = bounds;
        this.chunks = chunks;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    public static ServerLevel level(Supplier<MinecraftServer> server,
            @InfoParam(ParamTag.DIMENSION) String dimensionKey) {
        MinecraftServer current = server.get();
        if (current == null || !current.isSameThread()) {
            throw ForgeException.invalidState("Terrain reads require the server thread");
        }
        return ForgeEntityRefs.level(current, dimensionKey);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    public static ForgeLoadedTerrain of(ServerLevel level) {
        var border = level.getWorldBorder();
        var bounds = new WorldBounds(level.getMinBuildHeight(), level.getMaxBuildHeight(),
                border.getMinX(), border.getMinZ(), border.getMaxX(), border.getMaxZ());
        return new ForgeLoadedTerrain(bounds, level.getChunkSource()::getChunkNow);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    WorldBounds bounds() {
        return bounds;
    }

    /** Cell overlap follows WorldBorder.isWithinBounds(BlockPos), with widened arithmetic. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    public TerrainStatus status(@InfoParam(ParamTag.POSITION) BlockPos pos) {
        if (isOutsideBuildHeight(pos)
                || pos.getX() + 1.0 <= bounds.getMinX() || pos.getX() >= bounds.getMaxX()
                || pos.getZ() + 1.0 <= bounds.getMinZ() || pos.getZ() >= bounds.getMaxZ()) {
            return TerrainStatus.OUT_OF_BOUNDS;
        }
        return chunk(pos) == null ? TerrainStatus.UNLOADED : TerrainStatus.LOADED;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    public boolean contains(@InfoParam(ParamTag.AREA) Box3d box, @InfoParam(ParamTag.DISTANCE) double depth) {
        return box.minY() - depth >= bounds.getMinY() && box.maxY() <= bounds.getMaxY()
                && box.minX() >= bounds.getMinX() && box.maxX() <= bounds.getMaxX()
                && box.minZ() >= bounds.getMinZ() && box.maxZ() <= bounds.getMaxZ();
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private BlockGetter chunk(@InfoParam(ParamTag.POSITION) BlockPos pos) {
        int x = pos.getX() >> 4;
        int z = pos.getZ() >> 4;
        if (x != lastX || z != lastZ) {
            lastChunk = chunks.loaded(x, z);
            lastX = x;
            lastZ = z;
        }
        return lastChunk;
    }

    /** Consumers must discard the whole shape result if any required neighbor was absent. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    public boolean incomplete() {
        return incomplete;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    @Override
    public BlockState getBlockState(@InfoParam(ParamTag.POSITION) BlockPos pos) {
        if (isOutsideBuildHeight(pos)) return Blocks.VOID_AIR.defaultBlockState();
        var chunk = chunk(pos);
        if (chunk != null) return chunk.getBlockState(pos);
        incomplete = true;
        return Blocks.VOID_AIR.defaultBlockState();
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    @Override
    public FluidState getFluidState(@InfoParam(ParamTag.POSITION) BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    @Override
    public BlockEntity getBlockEntity(@InfoParam(ParamTag.POSITION) BlockPos pos) {
        if (isOutsideBuildHeight(pos)) return null;
        var chunk = chunk(pos);
        if (chunk != null) return chunk.getBlockEntity(pos);
        incomplete = true;
        return null;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    @Override public int getHeight() { return bounds.getMaxY() - bounds.getMinY(); }
    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    @Override public int getMinBuildHeight() { return bounds.getMinY(); }
}
