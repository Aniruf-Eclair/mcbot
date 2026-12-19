package mcbot.aniruf.perception.events;

import static org.junit.Assert.*;

import java.util.Set;
import java.util.UUID;
import mcbot.aniruf.perception.events.enums.EvidenceCoverage;
import mcbot.aniruf.perception.events.enums.EvidenceRange;
import mcbot.aniruf.perception.events.enums.WorldSector;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.server.perception.PerceptionEvents;
import mcbot.platform.api.server.perception.domain.PerceptionFact.*;
import org.junit.Test;

public class PerceptionMemoryTest {
    private final AnirufRef self = new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
    private final EntityRef other = new EntityRef(UUID.randomUUID(), self.dimensionKey());
    private final VecCoords origin = new VecCoords(0, 0, 0);
    private PerceptionEvents.Listener events;
    private int closes;
    private final PerceptionMemory memory = new PerceptionMemory(receiver -> {
        events = receiver;
        return () -> closes++;
    });

    private Pose pose(long tick) {
        return new Pose(self, tick, origin, 0f, 0f);
    }

    @Test public void footstepsMergeByEmitterAndBearingAtEventTime() {
        var rear = new VecCoords(0, 0, -3.1);
        events.sound(new Sound(pose(1), "step", other, rear, 16., true, null));
        events.sound(new Sound(pose(9), "step", other, rear, 16., true, null));
        var turned = new Pose(self, 10L, origin, 180f, 0f);
        events.sound(new Sound(turned, "step", other, rear, 16., true, null));
        var rows = memory.read(self, 12).getSounds();
        assertEquals(2, rows.size());
        assertEquals(RelativeDirection.AHEAD, rows.get(0).getDirection());
        var older = rows.get(1);
        assertEquals(RelativeDirection.BEHIND, older.getDirection());
        assertEquals(3, older.getDistance().intValue());
        assertEquals(2, older.getCount().intValue());
        assertEquals(1L, older.getFirstTick().longValue());
        assertEquals(3L, older.getAgeTicks().longValue());
        assertEquals(1, memory.read(self, 109).getSounds().size());
        assertTrue(memory.read(self, 110).getSounds().isEmpty());
        assertEquals(2, rows.size());
    }

    @Test public void passiveStepIdentitySurvivesObserverTurnAndUnchangedSnapshotReads() {
        var point = new VecCoords(0, 0, -3);
        events.sound(new Sound(pose(1), "step", other, point, 16., true, null));
        var first = memory.soundSnapshot(self, 1, null);
        assertNull(memory.soundSnapshot(self, 2, first.getVersion()));

        var turned = new Pose(self, 3L, origin, 180f, 0f);
        events.sound(new Sound(turned, "step", other, point, 16., true, null));
        var second = memory.soundSnapshot(self, 3, first.getVersion());
        var step = second.getObservations().get(0);
        assertEquals(1, second.getObservations().size());
        assertEquals(first.getObservations().get(0).getObservationId(), step.getObservationId());
        assertEquals(WorldSector.NORTH, step.getSector());
        assertEquals(2, step.getRepeats().intValue());
        assertEquals(2, memory.read(self, 3).getSounds().size());
        assertNull(memory.soundSnapshot(self, 3, second.getVersion()));

        var differentEmitter = new EntityRef(UUID.randomUUID(), self.dimensionKey());
        events.sound(new Sound(turned, "step", differentEmitter, point, 16., true, null));
        var third = memory.soundSnapshot(self, 3, second.getVersion());
        assertNotEquals(step.getObservationId(), third.getObservations().get(0).getObservationId());
        var rewind = memory.soundSnapshot(self, 2, third.getVersion());
        assertTrue(rewind.getObservations().isEmpty());
    }

    @Test public void suppressSelfOtherDimensionAndDistantOrInvalidSounds() {
        var point = new VecCoords(0, 0, 8);
        var cross = new EntityRef(other.uuid(), "minecraft:the_nether");
        events.sound(new Sound(pose(1), "step", self.entity(), point, 12., true, null));
        events.sound(new Sound(pose(1), "step", cross, point, 12., true, null));
        events.sound(new Sound(pose(1), "step", other, point, 7., true, null));
        events.sound(new Sound(pose(1), "call", null, point, Double.NaN, false, null));
        events.sound(new Sound(pose(1), "call", null, new VecCoords(0, 0, 40), 80., false, null));
        assertTrue(memory.read(self, 1).getSounds().isEmpty());
        assertTrue(events.watches(pose(2), point));
        assertFalse(events.watches(pose(2), new VecCoords(0, 0, -1)));
        assertFalse(events.watches(pose(2), new VecCoords(0, 14, 1)));
        assertFalse(events.watches(pose(2), new VecCoords(0, 0, 50)));
    }

    @Test public void passiveSoundUsesEventWorldBearingAndStableIdsForMergedSteps() {
        var rear = new VecCoords(0, 0, -3.1);
        events.sound(new Sound(pose(1), "step", other, rear, 16., true, null));
        var first = memory.soundSnapshot(self, 1);
        var event = first.getObservations().get(0);
        assertEquals(WorldSector.NORTH, event.getSector());
        assertEquals(EvidenceRange.NEAR, event.getRange());
        assertEquals(0f, event.getYaw(), 0f);
        assertEquals(EvidenceAssociation.key(self, other), event.getAssociationKey());
        var repeatedRead = memory.soundSnapshot(self, 2);
        assertEquals(first.getVersion(), repeatedRead.getVersion());
        assertSame(event, repeatedRead.getObservations().get(0));

        events.sound(new Sound(pose(3), "step", other, rear, 16., true, null));
        var merged = memory.soundSnapshot(self, 3).getObservations().get(0);
        assertEquals(event.getObservationId(), merged.getObservationId());
        assertTrue(merged.getVersion() > event.getVersion());
        assertEquals(2, merged.getRepeats().intValue());
        assertEquals(1L, merged.getFirstTick().longValue());
        assertEquals(3L, merged.getSampleTick().longValue());
        assertEquals(1, event.getRepeats().intValue());

        var turned = new Pose(self, 3L, origin, 180f, 10f);
        events.sound(new Sound(turned, "call", null, rear, 16., false, null));
        events.sound(new Sound(turned, "step", self.entity(), rear, 16., true, null));
        var view = memory.soundSnapshot(self, 4);
        assertEquals(2, view.getObservations().size());
        var call = view.getObservations().get(0);
        assertEquals(WorldSector.NORTH, call.getSector());
        assertEquals(180f, call.getYaw(), 0f);
        assertEquals(10f, call.getPitch(), 0f);
        assertNull(call.getAssociationKey());
        assertNotEquals(merged.getObservationId(), call.getObservationId());
        assertTrue(call.getVersion() > merged.getVersion());
        assertTrue(memory.soundSnapshot(self, 23).getObservations().isEmpty());
        assertEquals(2, memory.read(self, 23).getSounds().size());
    }

    @Test public void passiveSoundCapsCoverageAndClearsOnRebindRollbackAndClose() {
        for (int i = 0; i < 9; i++) {
            events.sound(new Sound(pose(10), "call", null, new VecCoords(0, i - 7, 0), 16., false, null));
        }
        var capped = memory.soundSnapshot(self, 10);
        assertEquals(EvidenceCoverage.PARTIAL, capped.getCoverage());
        assertTrue(capped.isTruncated());
        assertEquals(8, capped.getObservations().size());
        assertEquals(WorldSector.UP, capped.getObservations().get(0).getSector());
        assertEquals(WorldSector.HERE, capped.getObservations().get(1).getSector());
        assertEquals(WorldSector.DOWN, capped.getObservations().get(2).getSector());
        assertThrows(UnsupportedOperationException.class, () -> capped.getObservations().clear());
        assertTrue(memory.soundSnapshot(self, 9).getObservations().isEmpty());

        events.sound(new Sound(pose(12), "call", null, origin, 16., false, null));
        var rebound = new AnirufRef(self.entity());
        assertTrue(memory.soundSnapshot(rebound, 12).getObservations().isEmpty());
        assertSame(rebound, memory.soundSnapshot(rebound, 12).getBinding());
        events.limited(new Pose(rebound, 13L, origin, 0f, 0f));
        assertEquals(EvidenceCoverage.PARTIAL, memory.soundSnapshot(rebound, 13).getCoverage());
        assertEquals(EvidenceCoverage.COMPLETE, memory.soundSnapshot(rebound, 33).getCoverage());
        memory.close();
        events.sound(new Sound(pose(34), "call", null, origin, 16., false, null));
        assertEquals(EvidenceCoverage.SKIPPED, memory.soundSnapshot(self, 34).getCoverage());
        assertTrue(memory.soundSnapshot(self, 34).getObservations().isEmpty());
    }

    @Test public void recentDamageAndItemTransfersAreNotConsumedOnRead() {
        events.damage(new Damage(pose(1), "fire", 0f));
        events.damage(new Damage(pose(1), "fire", Float.NaN));
        events.damage(new Damage(pose(2), "fall", 0.5f));
        events.item(new Item(pose(2), "stone", 0, origin, true, true));
        events.item(new Item(pose(2), "stone", 2, origin, false, true));
        events.item(new Item(pose(2), "stone", 1, new VecCoords(1, 0, 2), true, false));
        for (int i = 0; i < 2; i++) {
            var result = memory.read(self, 50);
            assertEquals(1, result.getDamage().size());
            assertEquals(0.5f, result.getDamage().get(0).getAmount(), 0f);
            assertEquals(2, result.getItems().size());
            assertTrue(result.getItems().get(0).isPickup());
            assertFalse(result.getItems().get(0).isSelf());
            assertFalse(result.getItems().get(1).isPickup());
        }
        assertTrue(memory.read(self, 202).getDamage().isEmpty());
        assertTrue(memory.read(self, 202).getItems().isEmpty());
    }

    @Test public void structuresUseDistinctLatestFaceAdjacentPlacementsOnly() {
        for (int x : new int[]{-1, 0, 1, 1}) {
            events.block(new BlockChange(pose(1), new Coords(x, 0, 0), "stone", true, true, null));
        }
        events.block(new BlockChange(pose(2), new Coords(2, 1, 0), "stone", true, true, null));
        var groups = memory.read(self, 2).getStructures();
        assertEquals(1, groups.size());
        assertEquals(3, groups.get(0).getObservedBlocks().intValue());
        events.block(new BlockChange(pose(3), new Coords(0, 0, 0), "stone", false, true, null));
        assertTrue(memory.read(self, 3).getStructures().isEmpty());
        assertTrue(memory.read(self, 3).getOpenings().isEmpty());
        assertTrue(memory.read(self, 1203).getBlocks().isEmpty());
    }

    @Test public void openingNeedsTwoPreviouslyDisconnectedLocalAirComponentsAndOwnCut() {
        var cut = new Coords(0, 0, 0);
        var a = new Coords(-1, 0, 0);
        var b = new Coords(1, 0, 0);
        var connected = Set.of(a, b, new Coords(-1, 0, 1), new Coords(0, 0, 1), new Coords(1, 0, 1));
        events.block(new BlockChange(pose(1), cut, "stone", false, true, connected));
        events.block(new BlockChange(pose(2), cut, "stone", false, false, Set.of(a, b)));
        events.block(new BlockChange(pose(3), cut, "stone", false, true, Set.of(a)));
        assertTrue(memory.read(self, 3).getOpenings().isEmpty());
        events.block(new BlockChange(pose(4), cut, "stone", false, true, Set.of(a, b)));
        var openings = memory.read(self, 4).getOpenings();
        assertEquals(1, openings.size());
        assertEquals(a, openings.get(0).getFirstAir());
        assertEquals(b, openings.get(0).getSecondAir());
        assertTrue(memory.read(self, 1204).getOpenings().isEmpty());
    }

    @Test public void retainedRowsTruncationRebindAndShutdownAreBounded() {
        for (int i = 1; i <= 70; i++) events.damage(new Damage(pose(i), "fall", 1f));
        var view = memory.read(self, 70);
        assertTrue(view.isTruncated());
        assertEquals(6, view.getDamage().size());
        assertEquals(70L, view.getDamage().get(0).getTick().longValue());
        var rebound = new AnirufRef(self.entity());
        assertTrue(memory.read(rebound, 70).getDamage().isEmpty());
        events.limited(pose(80));
        assertTrue(memory.read(self, 81).isTruncated());
        assertFalse(memory.read(self, 280).isTruncated());
        events.damage(new Damage(pose(281), "fall", 1f));
        assertTrue(memory.read(self, 1).getDamage().isEmpty());
        memory.close();
        memory.close();
        assertEquals(1, closes);
        events.damage(new Damage(pose(2), "fall", 1f));
        assertTrue(memory.read(self, 2).getDamage().isEmpty());
    }
}
