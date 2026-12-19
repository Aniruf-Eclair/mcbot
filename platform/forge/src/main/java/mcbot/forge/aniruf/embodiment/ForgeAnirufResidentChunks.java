package mcbot.forge.aniruf.embodiment;

import static mcbot.aniruf.chunk.constant.ViewChunkLimits.RESIDENT_RADIUS;

import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import java.util.Comparator;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NaturalSpawner;

/** One companion per dimension. All mutations follow vanilla player registration on the server thread. */
public final class ForgeAnirufResidentChunks {
    // Region tickets start at FULL (33) minus radius. Levels 29..31 tick entities, 32 ticks blocks.
    private static final int SPAWN_RADIUS = NaturalSpawner.SPAWN_DISTANCE_CHUNK;
    private static final TicketType<ChunkPos> RESIDENT = TicketType.create(
            "mcbot:aniruf_resident", Comparator.comparingLong(ChunkPos::toLong));

    private final DistanceManager distance;
    private ChunkPos center;
    private int extraSpawnChunks = -1;

    public ForgeAnirufResidentChunks(@InfoParam(ParamTag.DISTANCE) DistanceManager distance) {
        this.distance = distance;
    }

    /** Return true only when taking over the vanilla player tickets. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    public boolean addPlayer(@InfoParam({ParamTag.CATEGORY, ParamTag.POSITION}) SectionPos section,
            @InfoParam(ParamTag.SUBJECT) boolean companion) {
        extraSpawnChunks = -1;
        if (!companion) return false;
        ChunkPos next = section.chunk();
        if (next.equals(center)) return true;
        if (center != null) removeTicket();
        center = next;
        distance.addRegionTicket(RESIDENT, center, RESIDENT_RADIUS, center);
        return true;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    public boolean removePlayer(
            @InfoParam({ParamTag.PREVIOUS, ParamTag.POSITION}) SectionPos previous,
            @InfoParam(ParamTag.SUBJECT) boolean companion) {
        extraSpawnChunks = -1;
        if (!companion) return false;
        // ChunkMap may already have assigned the new section to the player.
        if (previous.chunk().equals(center)) removeTicket();
        return true;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private void removeTicket() {
        distance.removeRegionTicket(RESIDENT, center, RESIDENT_RADIUS, center);
        center = null;
    }

    // Only the coarse vanilla spawn check. ChunkMap still filters spectators and the precise
    // 128-block distance using its own player list. No forceTicks flag or custom spawn rules.
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    public boolean inSpawnRange(long chunk) {
        return center != null && Math.abs(ChunkPos.getX(chunk) - center.x) <= SPAWN_RADIUS
                && Math.abs(ChunkPos.getZ(chunk) - center.z) <= SPAWN_RADIUS;
    }

    // Vanilla uses one map for player ticket sources and natural spawning. Keep that map
    // untouched and union its spawn coverage with the companion's only when membership changes.
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    public int spawnChunkCount(Long2ByteMap vanilla) {
        if (center == null) return vanilla.size();
        if (extraSpawnChunks < 0) {
            extraSpawnChunks = 0;
            for (int x = center.x - SPAWN_RADIUS; x <= center.x + SPAWN_RADIUS; x++) {
                for (int z = center.z - SPAWN_RADIUS; z <= center.z + SPAWN_RADIUS; z++) {
                    if (!vanilla.containsKey(ChunkPos.asLong(x, z))) extraSpawnChunks++;
                }
            }
        }
        return vanilla.size() + extraSpawnChunks;
    }
}
