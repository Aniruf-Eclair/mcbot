package mcbot.aniruf.perception;

import static org.junit.Assert.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.Box3d;
import mcbot.aniruf.perception.block.domain.BlockParam;
import mcbot.aniruf.perception.drop.domain.DropParam;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.environment.domain.EnvironmentParam;
import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.aniruf.perception.group.domain.GroupParam;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.perception.scene.SceneQuery;
import mcbot.aniruf.perception.scene.domain.SceneParam;
import mcbot.aniruf.perception.visible.VisibleQuery;
import mcbot.aniruf.perception.visible.domain.VisibleParam;
import mcbot.platform.api.entity.entitySet.motion.domain.EntitySetMotionKind;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import org.junit.Test;

public class SceneObservationTest extends ObservationFixture {
    private final NearbyParam range = new NearbyParam(4d, 10);
    private final BlockParam target = new BlockParam(floor, 4d, null, null);
    private final DropParam apples = new DropParam(4d, 5);
    private final EnvironmentParam surroundings = new EnvironmentParam();

    @Test public void sceneMatchesStandaloneObservationsWithOneSetOfNativeReads() throws Exception {
        var field = new VisibleParam(4d, 40f, 30f, 2, 0);
        var groups = new GroupParam(range, null);
        var scene = queue.submit(queries.getScene(), new SceneParam(field, range, target, apples, groups, surroundings));
        range.setTimestamp(55L);
        var sight = queue.submit(visible, field);
        var neighbors = queue.submit(nearby, new NearbyParam(4d, 10));
        var cell = queue.submit(block, target);
        var drops = queue.submit(drop, apples);
        var partition = queue.submit(queries.getGroup(), groups);
        var environment = queue.submit(queries.getEnvironment(), surroundings);
        queue.tick(1);
        finish(2, scene, partition);
        var result = scene.join();
        assertEquals(sight.join(), result.getVisible());
        assertEquals(neighbors.join(), result.getNearby());
        assertEquals(cell.join(), result.getBlock());
        assertEquals(drops.join(), result.getDrop());
        assertEquals(partition.join(), result.getGroup());
        assertEquals(environment.join(), result.getEnvironment());
        assertEquals(3, result.getEntities().size());
        assertEquals(4, result.getBlocks().size());
        assertEquals(Visibility.VISIBLE, result.getEntities().get(0).getVisibility());
        assertTrue(result.getEntities().get(0).isNearby());
        assertEquals(behindWall, result.getEntities().get(1).getEntity());
        assertEquals(Visibility.NOT_OBSERVED, result.getEntities().get(1).getVisibility());
        assertTrue(result.getEntities().get(2).isDroppedItem());
        assertEquals(Visibility.UNKNOWN_TERRAIN, result.getBlocks().get(3).getVisibility());
        assertEquals(2, scans);
        assertEquals(1, lookups);
        assertEquals(1, bodyReads);
        assertEquals(1, geometryReads);
        assertEquals(4, inspections);
        assertEquals(3, entityReads);
        assertEquals(3, itemReads);
        assertEquals(0, equipmentReads);
    }

    @Test public void partialVisibilityStaysExplicitThroughTheCacheAndSceneMerge() throws Exception {
        var limited = new VisibleQuery(new VisionQuery(probe -> {
            scans++;
            var budget = probe.getEntityRayBudget();
            while (budget.tryAcquire()) { /* Fully occluded candidates. */ }
            return new VisionQueryResult(VecCoords.of(0, 2.6, 0), 0f, 0f, java.util.Optional.empty(), List.of());
        }));
        var combined = new SceneQuery(limited, nearby, block, drop, queries.getGroup(), queries.getEnvironment());
        var field = new VisibleParam(4d, 40f, 30f, 2, 0);
        var sight = queue.submit(limited, field);
        var scene = queue.submit(combined, new SceneParam(field, null, null, null, null, null));
        finish(1, sight, scene);
        assertEquals(1, scans);
        assertFalse(sight.join().isEntityLimitReached());
        assertTrue(sight.join().isEntityRaysTruncated());
        assertEquals(sight.join(), scene.join().getVisible());
    }

    @Test public void expensiveVisionIsNotReplayedWhenTheBudgetDefersOtherParts() throws Exception {
        var field = new VisibleParam(4d, 40f, 30f, 2, 2);
        var scene = queue.submit(queries.getScene(), new SceneParam(field, range, target, apples, null, surroundings));
        queue.tick(10);
        assertFalse(scene.isDone());
        assertEquals(1, scans);
        assertEquals(0, lookups);
        finish(11, scene);
        var result = scene.join();
        assertEquals(10L, result.getVisible().getSampleTick().longValue());
        assertEquals(11L, result.getBlock().getSampleTick().longValue());
        assertEquals(11L, result.getNearby().getSampleTick().longValue());
        assertEquals(2, scans);
        assertEquals(1, lookups);
        assertEquals(4, result.getBlocks().size());
        var floorView = result.getBlocks().get(0);
        assertEquals(floor, floorView.getRef());
        assertTrue(floorView.getFieldHit().getFaces().containsKey(InteractBlockFace.UP));
        assertTrue(floorView.getTargetHit().getFaces().containsKey(InteractBlockFace.NORTH));
        assertEquals(11, floorView.getInspection().getDetails().getSkyLight().intValue());
        assertEquals(4, floorView.getInspection().getDetails().getBlockLight().intValue());
        assertTrue(floorView.getInspection().getDetails().getFluid().isSource());
        assertNull(result.getEnvironment().getFeet().getDetails().getFluid());
        assertEquals(TerrainStatus.UNLOADED, result.getEnvironment().getOverhead().getStatus());
    }

    @Test public void dropOnlySceneDoesNotStartOtherObservations() throws Exception {
        var scene = queue.submit(queries.getScene(), new SceneParam(null, null, null, apples, null, null));
        finish(1, scene);
        var result = scene.join();
        assertNull(result.getVisible());
        assertNull(result.getNearby());
        assertNull(result.getBlock());
        assertNull(result.getEnvironment());
        assertNull(result.getGroup());
        assertTrue(result.getBlocks().isEmpty());
        assertEquals(1, result.getEntities().size());
        assertEquals(Visibility.NOT_REQUESTED, result.getEntities().get(0).getVisibility());
        assertEquals(0, entityReads + equipmentReads + inspections + geometryReads + scans);
    }

    @Test public void shortPoseOnPartialBlockHandlesNegativeCoordinatesAndSharedCells() {
        bounds = new Box3d(-1.1, 0.5, -0.4, -0.5, 1, 0.2);
        var future = queue.submit(queries.getEnvironment(), surroundings);
        queue.tick(1);
        var environment = future.join();
        assertEquals(new Coords(-1, 0, -1), environment.getBelowFeet().getRef().block());
        assertEquals(environment.getFeet(), environment.getBelowFeet());
        assertEquals(environment.getFeet(), environment.getHead());
        assertEquals(new Coords(-1, 1, -1), environment.getOverhead().getRef().block());
        assertEquals(2, inspections);
    }

    @Test public void groupMotionUsesOnlyTheRequestedSamplesAndKeepsTheInitialSceneObservation() throws Exception {
        var groups = new GroupParam(range, 4);
        var scene = queue.submit(queries.getScene(), new SceneParam(null, range, null, null, groups, null));
        var separate = queue.submit(queries.getGroup(), groups);
        for (int i = 0; i < 4; i++) {
            entries.clear();
            add(seen, 1 + i % 2, 0);
            queue.tick(i + 1L);
        }
        finish(5, scene, separate);
        assertEquals(4, lookups);
        assertEquals(4, entityReads);
        assertEquals(1L, scene.join().getNearby().getSampleTick().longValue());
        assertEquals(separate.join(), scene.join().getGroup());
        var result = separate.join();
        assertEquals(List.of(1L, 2L, 3L, 4L), result.getSampleTicks());
        assertEquals(1, result.getGroups().size());
        assertTrue(result.getGroups().get(0).getMotion().getKinds().contains(EntitySetMotionKind.OSCILLATING));

        var fresh = queue.submit(queries.getGroup(), new GroupParam(range, 1));
        finish(100, fresh);
        assertFalse(fresh.join().getGroups().get(0).getMotion().getKinds().contains(EntitySetMotionKind.OSCILLATING));
    }

    @Test public void emptyWindowClearsOldMembersAndCancellationStopsFurtherReads() throws Exception {
        var groups = new GroupParam(range, 2);
        var future = queue.submit(queries.getGroup(), groups);
        var cancelled = queue.submit(queries.getGroup(), new GroupParam(range, 20));
        queue.tick(1);
        assertTrue(cancelled.cancel(false));
        entries.clear();
        finish(2, future);
        queue.tick(100);
        assertTrue(future.join().getGroups().isEmpty());
        assertEquals(2, lookups);
    }

    @Test public void invalidGroupOrEmptySceneFailsBeforeExpensiveReads() {
        var empty = queue.submit(queries.getScene(), new SceneParam(null, null, null, null, null, null));
        var invalid = queue.submit(queries.getScene(), new SceneParam(new VisibleParam(4d, null, null, 4, 4),
                range, target, apples, new GroupParam(range, 21), surroundings));
        assertTrue(assertThrows(CompletionException.class, empty::join).getCause() instanceof PerceptionException);
        assertTrue(assertThrows(CompletionException.class, invalid::join).getCause() instanceof PerceptionException);
        queue.tick(1);
        assertEquals(0, bodyReads + scans + inspections + lookups);
    }

    private void finish(long tick, CompletableFuture<?>... requests) throws InterruptedException {
        var done = CompletableFuture.allOf(requests);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!done.isDone() && System.nanoTime() < deadline) {
            queue.tick(tick++);
            Thread.sleep(1);
        }
        assertTrue("Worker did not complete", done.isDone());
        done.join();
    }
}
