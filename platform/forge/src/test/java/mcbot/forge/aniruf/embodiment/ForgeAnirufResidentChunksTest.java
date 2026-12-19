package mcbot.forge.aniruf.embodiment;

import static org.junit.Assert.*;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import mcbot.forge.world.chunk.TicketTable;
import mcbot.forge.world.terrain.TerrainFixture;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import org.junit.Test;

public class ForgeAnirufResidentChunksTest extends TerrainFixture {
    private final TicketTable world = new TicketTable();
    private final ForgeAnirufResidentChunks local = new ForgeAnirufResidentChunks(world);
    private final SectionPos here = SectionPos.of(-15, 3, 9);

    @Test public void regionRemainsIndependentOfPlayerSimulationDistance() throws ReflectiveOperationException {
        assertTrue(local.addPlayer(here, true));
        world.updateSimulationDistance(23);
        world.flushTicking();
        assertFalse(world.shouldForceTicks(here.chunk().toLong()));
        assertEquals(4, world.lastRegionRadius);
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                long chunk = ChunkPos.asLong(here.x() + dx, here.z() + dz);
                int distance = Math.max(Math.abs(dx), Math.abs(dz));
                assertEquals(distance <= 2, world.inEntityTickingRange(chunk));
                assertEquals(distance <= 3, world.inBlockTickingRange(chunk));
            }
        }
        assertTrue(local.removePlayer(here, true));
        world.flushTicking();
        assertFalse(world.hasTickets());
        assertFalse(world.inEntityTickingRange(here.chunk().toLong()));
    }

    @Test public void movingReleasesOldPositionAndRemovingOneDimensionLeavesTheOtherAlone() {
        TicketTable secondWorld = new TicketTable();
        var other = new ForgeAnirufResidentChunks(secondWorld);
        SectionPos next = SectionPos.of(55, -1, 29);
        local.addPlayer(here, true);
        local.addPlayer(next, true);
        local.removePlayer(here, true);
        assertTrue(local.inSpawnRange(next.chunk().toLong()));
        assertFalse(local.inSpawnRange(here.chunk().toLong()));
        other.addPlayer(next, true);
        local.removePlayer(next, true);
        assertFalse(world.hasTickets());
        assertFalse(local.inSpawnRange(next.chunk().toLong()));
        assertTrue(secondWorld.hasTickets());
        assertTrue(other.inSpawnRange(next.chunk().toLong()));
        secondWorld.removeTicketsOnClosing();
        assertFalse(secondWorld.hasTickets());
    }

    @Test public void sameChunkHumanAndCompanionNeverRemoveEachOthersTickets() {
        ChunkPos center = here.chunk();
        assertFalse(local.addPlayer(here, false));
        world.addRegionTicket(TicketType.PLAYER, center, 12, center);
        local.addPlayer(here, true);
        local.removePlayer(here, true);
        assertTrue(world.hasTickets());
        local.addPlayer(here, true);
        assertFalse(local.removePlayer(here, false));
        world.removeRegionTicket(TicketType.PLAYER, center, 12, center);
        assertTrue(world.hasTickets());
        local.removePlayer(here, true);
        assertFalse(world.hasTickets());
    }

    @Test public void spawningCountsTheVanillaUnionAndInvalidatesWhenHumanMoves() {
        var vanilla = new Long2ByteOpenHashMap();
        assertEquals(0, local.spawnChunkCount(vanilla));
        local.addPlayer(here, true);
        assertEquals(289, local.spawnChunkCount(vanilla));
        assertTrue(local.inSpawnRange(ChunkPos.asLong(here.x() - 8, here.z() + 8)));
        assertFalse(local.inSpawnRange(ChunkPos.asLong(here.x(), here.z() + 9)));
        for (int delta : new int[] {0, 1, 17, 0}) {
            SectionPos human = SectionPos.of(here.x() + delta, 6, here.z());
            local.addPlayer(human, false);
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    vanilla.put(ChunkPos.asLong(human.x() + dx, human.z() + dz), (byte) 0);
                }
            }
            assertEquals(289 + delta * 17, local.spawnChunkCount(vanilla));
            assertEquals(289, vanilla.size());
            local.removePlayer(human, false);
            vanilla.clear();
            assertEquals(289, local.spawnChunkCount(vanilla));
        }
        local.removePlayer(here, true);
        assertEquals(0, local.spawnChunkCount(vanilla));
    }

}
