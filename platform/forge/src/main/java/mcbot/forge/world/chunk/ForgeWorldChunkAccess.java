package mcbot.forge.world.chunk;

import java.util.Comparator;
import java.util.function.Predicate;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.world.chunk.WorldChunkAccess;
import mcbot.platform.api.world.chunk.domain.ChunkRef;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;

/** One owner in one level. Retain the original ticket table for cleanup even after a level change. */
public final class ForgeWorldChunkAccess implements WorldChunkAccess {
    private static final int CHUNK_LIMIT = Level.MAX_LEVEL_SIZE >> 4;
    @InfoParam({ParamTag.EVIDENCE, ParamTag.POSITION})
    private final TicketType<ChunkPos> observation = TicketType.create(
            "mcbot:observation", Comparator.comparingLong(ChunkPos::toLong));
    @InfoParam(ParamTag.DIMENSION)
    private final String dimension;
    private final WorldBorder border;
    @InfoParam(ParamTag.DISTANCE)
    private final DistanceManager distance;
    @InfoParam(ParamTag.STATUS)
    private final Predicate<ChunkRef> loaded;

    public ForgeWorldChunkAccess(ServerLevel level) {
        this(ForgeEntityRefs.dimensionKey(level), level.getWorldBorder(),
                level.getChunkSource().chunkMap.getDistanceManager(),
                ref -> level.getChunkSource().getChunkNow(ref.getX(), ref.getZ()) != null);
    }

    ForgeWorldChunkAccess(
            @InfoParam(ParamTag.DIMENSION) String dimension, WorldBorder border,
            @InfoParam(ParamTag.DISTANCE) DistanceManager distance,
            @InfoParam(ParamTag.STATUS) Predicate<ChunkRef> loaded) {
        this.dimension = dimension;
        this.border = border;
        this.distance = distance;
        this.loaded = loaded;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    @Override
    public boolean isLoaded(@InfoParam({ParamTag.AREA, ParamTag.REFERENCE}) ChunkRef chunk) {
        return dimension.equals(chunk.getDimensionKey()) && loaded.test(chunk);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.INTENTION})
    @Override
    public boolean request(@InfoParam({ParamTag.AREA, ParamTag.REFERENCE}) ChunkRef chunk) {
        int x = chunk.getX();
        int z = chunk.getZ();
        if (!dimension.equals(chunk.getDimensionKey()) || x < -CHUNK_LIMIT || x >= CHUNK_LIMIT
                || z < -CHUNK_LIMIT || z >= CHUNK_LIMIT) return false;
        ChunkPos pos = new ChunkPos(x, z);
        if (!border.isWithinBounds(pos) || loaded.test(chunk)) return false;
        // Radius zero means FULL (33), without block or entity ticking.
        distance.addRegionTicket(observation, pos, 0, pos);
        return true;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    @Override
    public void release(@InfoParam({ParamTag.AREA, ParamTag.REFERENCE}) ChunkRef chunk) {
        // The border can shrink while the ticket is held.
        if (!dimension.equals(chunk.getDimensionKey())) return;
        ChunkPos pos = new ChunkPos(chunk.getX(), chunk.getZ());
        distance.removeRegionTicket(observation, pos, 0, pos);
    }
}
