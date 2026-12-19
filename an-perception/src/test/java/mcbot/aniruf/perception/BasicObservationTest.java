package mcbot.aniruf.perception;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.aniruf.perception.block.domain.BlockParam;
import mcbot.aniruf.perception.constant.PerceptionLimits;
import mcbot.aniruf.perception.drop.domain.DropParam;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.perception.visible.domain.VisibleParam;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.entities.domain.WorldEntityRefEntry;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import org.junit.Test;

public class BasicObservationTest extends ObservationFixture {
    @Test public void visibilityDoesNotDecidePresenceAndReusesBoundVision() {
        var range = queue.submit(nearby, new NearbyParam(3d, 10));
        var look = queue.submit(visible, new VisibleParam(3d, 40f, 30f, 1, null));
        var direct = queue.submit(vision, new VisionParam(3d, 40f, 30f, 1, 0, false, null));
        assertEquals(0, lookups + scans);
        queue.tick(1);
        assertEquals(List.of(seen, behindWall, item), range.join().getEntities().stream()
                .map(value -> value.getSnapshot().ref()).toList());
        assertEquals(3d, range.join().getEntities().get(2).getLocation().getDistance(), 0d);
        assertEquals(direct.join().getObservation(), look.join().getObservation());
        assertTrue(look.join().isEntityLimitReached());
        assertEquals(seen, look.join().getObservation().entityHits().get(0).entity());
        assertEquals(1, scans);
        assertEquals(0, inspections + itemReads);
    }

    @Test public void dropsAvoidTerrainEquipmentAndUnrelatedEntitySnapshots() {
        add(ref(4), 3, 3); // in the box, outside the sphere
        add(item, 3, 0);
        var first = queue.submit(drop, new DropParam(3d, 1));
        var again = queue.submit(drop, new DropParam(3d, 5));
        queue.tick(1);
        assertEquals(first.join(), again.join());
        assertEquals(1, lookups);
        assertEquals(3, itemReads);
        assertEquals(1, bodyReads);
        assertEquals(0, entityReads + geometryReads + equipmentReads + inspections + scans);
        stack.setCount(6);
        var apple = first.join().getDrops().get(0);
        assertEquals(4, apple.getCount().intValue());
        assertEquals("minecraft:apple", apple.getItemId());
        assertEquals(positions.get(item), apple.getLocation().getPosition());
        var next = queue.submit(drop, new DropParam(3d, 5));
        queue.tick(2);
        assertEquals(6, next.join().getDrops().get(0).getCount().intValue());
        assertEquals(2, lookups);
    }

    @Test public void boundsAndMissingPositionsAreExplicitAndDetailReadsFollowFiltering() {
        entries.add(new WorldEntityRefEntry(ref(20), Optional.empty()));
        add(self.entity(), 0, 0);
        for (int i = 100; i < 100 + PerceptionLimits.MAX_CANDIDATES; i++) add(ref(i), 4, 0);
        var limited = queue.submit(nearby, new NearbyParam(5d, 1));
        var all = queue.submit(nearby, new NearbyParam(5d, PerceptionLimits.MAX_CANDIDATES));
        queue.tick(10);
        assertTrue(all.join().isTruncated());
        assertEquals(1, all.join().getMissingPositions().intValue());
        assertEquals(PerceptionLimits.MAX_CANDIDATES - 2, entityReads);
        assertEquals(1, lookups);
        assertEquals(seen, limited.join().getEntities().get(0).getLocation().getEntity());
        assertTrue(limited.join().isTruncated());
    }

    @Test public void unknownIsNotAirAndInspectionIsDetachedFromTheAdapter() {
        var loaded = queue.submit(block, new BlockParam(floor, 4d, null, null));
        var plain = queue.submit(block, new BlockParam(floor, null, null, null));
        var absent = queue.submit(block, new BlockParam(unknown, 4d, null, null));
        queue.tick(10);
        fluid.setAmount(1);
        assertEquals(2, inspections);
        assertEquals(1, scans);
        assertEquals(8, loaded.join().getBlock().getDetails().getFluid().getAmount().intValue());
        assertTrue(loaded.join().getHit().getFaces().containsKey(InteractBlockFace.NORTH));
        assertEquals(Visibility.VISIBLE, loaded.join().getVisibility());
        assertEquals(Visibility.NOT_REQUESTED, plain.join().getVisibility());
        assertEquals(Visibility.UNKNOWN_TERRAIN, absent.join().getVisibility());
        assertEquals(TerrainStatus.UNLOADED, absent.join().getBlock().getStatus());
        assertNull(absent.join().getBlock().getAir());
        assertNull(absent.join().getBlock().getDetails());
    }

    @Test public void invalidParametersFailBeforeReadingTheWorld() {
        var failures = List.of(queue.submit(nearby, new NearbyParam(Double.NaN, 1)),
                queue.submit(drop, new DropParam(4d, 0)),
                queue.submit(visible, new VisibleParam(1d, null, 181f, 1, 0)),
                queue.submit(visible, new VisibleParam(1d, null, null, 0, 0)),
                queue.submit(block, new BlockParam(new BlockRef("other", floor.block()), 4d, null, null)));
        queue.tick(4);
        for (var failure : failures) {
            assertTrue(assertThrows(CompletionException.class, failure::join).getCause() instanceof PerceptionException);
        }
        assertEquals(0, bodyReads + inspections + scans + lookups);
    }
}
