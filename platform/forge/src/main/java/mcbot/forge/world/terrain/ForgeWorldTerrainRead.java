package mcbot.forge.world.terrain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.world.terrain.TerrainRevision;
import mcbot.platform.api.world.terrain.TerrainVolumes;
import mcbot.platform.api.world.terrain.WorldTerrainRead;
import mcbot.platform.api.world.terrain.constant.TerrainLimits;
import mcbot.platform.api.world.terrain.domain.TerrainCell;
import mcbot.platform.api.world.terrain.domain.TerrainQueryParam;
import mcbot.platform.api.world.terrain.domain.TerrainQueryResult;
import mcbot.platform.api.world.terrain.domain.WorldBounds;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

public final class ForgeWorldTerrainRead implements WorldTerrainRead {
    private final Supplier<MinecraftServer> server;
    private final ForgeTerrainRevision.Index revisions = new ForgeTerrainRevision.Index();

    public ForgeWorldTerrainRead(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    @Override public Optional<TerrainRevision> watch(@InfoParam(ParamTag.REFERENCE) BlockRef block) {
        if (ForgeLoadedTerrain.level(server, block.dimensionKey()) == null) return Optional.empty();
        return Optional.of(revisions.watch(block));
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.EVENT})
    public static void changed(@InfoParam(ParamTag.DIMENSION) Level level,
            @InfoParam(ParamTag.POSITION) int x, @InfoParam(ParamTag.POSITION) int z,
            @InfoParam(ParamTag.DISTANCE) int width) {
        if (!(level instanceof ServerLevel world)) return;
        var ctx = ForgePlatformContext.getOrNull();
        if (ctx != null && ctx.belongsTo(world.getServer()) && world.getServer().isSameThread()
                && ctx.worldTerrain() instanceof ForgeWorldTerrainRead terrain) {
            terrain.revisions.changed(ForgeEntityRefs.dimensionKey(level), x, z, width);
        }
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private ForgeLoadedTerrain terrain(@InfoParam(ParamTag.DIMENSION) String dimensionKey) {
        var level = ForgeLoadedTerrain.level(server, dimensionKey);
        return level == null ? null : ForgeLoadedTerrain.of(level);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    @Override
    public Optional<WorldBounds> bounds(@InfoParam(ParamTag.DIMENSION) String dimensionKey) {
        return Optional.ofNullable(terrain(dimensionKey)).map(ForgeLoadedTerrain::bounds);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    @Override
    public TerrainStatus status(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) BlockRef block) {
        var terrain = terrain(block.dimensionKey());
        var pos = block.block();
        return terrain == null ? TerrainStatus.UNKNOWN_DIMENSION
                : terrain.status(new BlockPos(pos.x(), pos.y(), pos.z()));
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    @Override
    public TerrainQueryResult sample(@InfoParam(ParamTag.GOAL) TerrainQueryParam param) {
        return sample(terrain(param.getDimensionKey()), param);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    static TerrainQueryResult sample(ForgeLoadedTerrain terrain, @InfoParam(ParamTag.GOAL) TerrainQueryParam param) {
        Coords min = param.getMin();
        Coords max = param.getMax();
        int count = TerrainVolumes.cellCount(min, max);
        if (count == 0) {
            throw ForgeException.invalidArgument("Expected ordered corners spanning at most " + TerrainLimits.MAX_CELLS + " blocks");
        }
        List<TerrainCell> cells = new ArrayList<>(count);
        // Offsets are bounded even for inclusive corners at Integer.MAX_VALUE.
        int width = max.x() - min.x() + 1;
        int depth = max.z() - min.z() + 1;
        var pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < count; i++) {
            pos.set(min.x() + i % width, min.y() + i / width / depth, min.z() + i / width % depth);
            var coords = new Coords(pos.getX(), pos.getY(), pos.getZ());
            var status = terrain == null ? TerrainStatus.UNKNOWN_DIMENSION : terrain.status(pos);
            if (status == TerrainStatus.LOADED) {
                var state = terrain.getBlockState(pos);
                String key = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                cells.add(new TerrainCell(coords, status, key, state.isAir()));
            } else {
                cells.add(new TerrainCell(coords, status, null, null));
            }
        }
        return new TerrainQueryResult(List.copyOf(cells));
    }
}
