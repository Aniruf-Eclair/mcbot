package mcbot.forge.world.environment;

import java.util.Optional;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.world.terrain.ForgeLoadedTerrain;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.world.environment.WorldEnvironmentRead;
import mcbot.platform.api.world.environment.domain.ClimateResult;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

@RequiredArgsConstructor
public final class ForgeWorldEnvironmentRead implements WorldEnvironmentRead {
    private final Supplier<MinecraftServer> server;

    @Override
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.WEATHER, MethodTag.OBSERVATION})
    public ClimateResult climate(@InfoParam(ParamTag.POSITION) BlockRef at) {
        var level = ForgeLoadedTerrain.level(server, at.dimensionKey());
        var pos = position(at);
        var status = level == null ? TerrainStatus.UNKNOWN_DIMENSION : ForgeLoadedTerrain.of(level).status(pos);
        if (status != TerrainStatus.LOADED) return new ClimateResult(status, null, null, null, null, null, null, null);
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        Boolean sky = chunk.isLightCorrect() ? level.canSeeSky(pos) : null;
        Integer light = chunk.isLightCorrect() ? level.getMaxLocalRawBrightness(pos) : null;
        String biome = null, precipitation = null;
        Float temperature = null;
        if (biomeCellsLoaded(level, pos)) {
            var holder = level.getBiome(pos);
            biome = holder.unwrapKey().map(key -> key.location().toString()).orElse(null);
            temperature = holder.value().getBaseTemperature();
            // Only the already loaded column is consulted. Snow and rain are mutually exclusive.
            if (sky != null) {
                var exposed = sky && level.isRaining()
                        && chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX() & 15, pos.getZ() & 15) < pos.getY();
                precipitation = (exposed ? holder.value().getPrecipitationAt(pos) : Biome.Precipitation.NONE)
                        .name().toLowerCase(java.util.Locale.ROOT);
            }
        }
        return new ClimateResult(status, biome, temperature, sky, light, level.isRaining(),
                level.isThundering(), precipitation);
    }

    /** Vanilla's fuzzy zoom selects one of the corners of the quart lattice shifted by two cells. */
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    private static boolean biomeCellsLoaded(ServerLevel level, @InfoParam(ParamTag.POSITION) BlockPos pos) {
        for (int x = (pos.getX() - 2) >> 4; x <= (pos.getX() + 2) >> 4; x++) {
            for (int z = (pos.getZ() - 2) >> 4; z <= (pos.getZ() + 2) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    @Override
    @InfoMethod({MethodTag.STRUCTURE, MethodTag.OBSERVATION})
    public Optional<String> coveringPiece(@InfoParam(ParamTag.POSITION) BlockRef at) {
        var level = ForgeLoadedTerrain.level(server, at.dimensionKey());
        var pos = position(at);
        if (level == null || ForgeLoadedTerrain.of(level).status(pos) != TerrainStatus.LOADED) return Optional.empty();
        var chunks = level.getChunkSource();
        var local = chunks.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        // Bound the work even in unusually dense generated chunks. Never ask StructureManager
        // to resolve an unloaded start. Absence of a match carries no negative evidence.
        int lookups = 8, pieces = 96;
        for (var entry : local.getAllReferences().entrySet()) {
            if (--lookups < 0) break;
            for (long key : entry.getValue()) {
                if (--lookups < 0) return Optional.empty();
                var chunk = chunks.getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
                if (chunk == null) continue;
                var start = chunk.getStartForStructure(entry.getKey());
                if (start == null || !start.isValid()) continue;
                for (var piece : start.getPieces()) {
                    if (--pieces < 0) return Optional.empty();
                    if (!piece.getBoundingBox().isInside(pos)) continue;
                    var id = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(entry.getKey());
                    if (id != null) return Optional.of(id.toString());
                }
            }
        }
        return Optional.empty();
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    private static BlockPos position(@InfoParam(ParamTag.REFERENCE) BlockRef at) {
        var cell = at.block();
        return new BlockPos(cell.x(), cell.y(), cell.z());
    }
}
