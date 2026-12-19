package mcbot.aniruf.perception;

import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.ENTITY_LIMIT;
import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.LANDMARK_LIMIT;
import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.RANGE;
import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.REFERENCE_LIMIT;
import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.REFERENCE_TTL_TICKS;
import static mcbot.aniruf.perception.scene.enums.RelativeDirection.AHEAD;
import static mcbot.aniruf.perception.scene.enums.RelativeDirection.AHEAD_LEFT;
import static mcbot.aniruf.perception.scene.enums.RelativeDirection.AHEAD_RIGHT;
import static mcbot.aniruf.perception.scene.enums.RelativeDirection.LEFT;
import static mcbot.aniruf.perception.scene.enums.SceneReferenceStatus.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.perception.block.domain.BlockParam;
import mcbot.aniruf.perception.environment.domain.EnvironmentResult;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.scene.domain.SceneObservationParam;
import mcbot.aniruf.perception.scene.domain.SceneObservationResult;
import mcbot.aniruf.perception.scene.domain.SceneReferenceParam;
import mcbot.aniruf.perception.scene.domain.SceneReferenceResult;
import mcbot.aniruf.perception.scene.mcp.SceneMcpController;
import mcbot.aniruf.perception.visible.domain.VisibleParam;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import org.junit.Test;

public class SceneReferenceTest extends ObservationFixture {
    private final SceneReferenceResolver references = new SceneReferenceResolver();
    private final SceneMcpController controller = new SceneMcpController(queue, queries.getScene(), references);

    @Test public void locationAndVisibleContactStayInTheFrameUsedToObserveThem() {
        var oak = new BlockRef("world", new Coords(3, 2, 4));
        var hit = new VecCoords(3.375, 2.7, 4);
        landmarkTypes.put(oak, "minecraft:oak_log");
        fieldHits = List.of(new VisionBlockHit(oak, 5d, Map.of(InteractBlockFace.NORTH, hit,
                InteractBlockFace.EAST, new VecCoords(4, 2.7, 4.5))));
        var reply = controller.observeEnvironment();
        queue.tick(30);
        assertFalse(reply.isDone());
        assertEquals(1, scans);
        assertEquals(0, lookups);

        yaw = -90f;
        queue.tick(31);
        var observation = reply.join();
        var landmark = observation.getLandmarks().get(0);
        assertEquals("minecraft:oak_log", landmark.getTypeKey());
        assertEquals(AHEAD_LEFT, landmark.getDirection());
        assertEquals(Math.hypot(Math.hypot(3.375, 4), 0.1), landmark.getDistance(), 1e-10);
        var fixed = resolve(landmark.getReferenceId(), 31);
        assertEquals(RESOLVED, fixed.getStatus());
        assertEquals("world", fixed.getDimensionKey());
        assertEquals(hit, fixed.getWorldPoint());
        assertEquals(oak, fixed.getBlock());
        assertEquals("minecraft:oak_log", fixed.getBlockTypeKey());
        assertNull(fixed.getEntity());
        assertEquals(30L, fixed.getFrame().getSampleTick().longValue());
        assertEquals(0, fixed.getFrame().getYaw(), 0);
        assertEquals(new VecCoords(0, 2.6, 0), fixed.getFrame().getOrigin());

        var visual = observation.getEntities().get(0);
        assertEquals(LEFT, visual.getDirection());
        assertEquals(30L, visual.getSampleTick().longValue());
        var nearby = observation.getEntities().get(1);
        assertEquals(AHEAD, nearby.getDirection());
        assertEquals(31L, nearby.getSampleTick().longValue());
        var dynamic = resolve(nearby.getReferenceId(), 32);
        assertEquals(RESOLVED, dynamic.getStatus());
        assertEquals(behindWall, dynamic.getEntity());
        assertNull(dynamic.getWorldPoint());
        assertNull(dynamic.getBlock());
        assertEquals(-90, dynamic.getFrame().getYaw(), 0);
        positions.put(behindWall, new VecCoords(1, 1, 8));
        assertEquals(new VecCoords(1, 1, 8), entities.read(dynamic.getEntity()).placement().position());
        assertEquals(5, inspections);

        landmarkTypes.put(oak, "minecraft:birch_log");
        var changed = queue.submit(block, new BlockParam(fixed.getBlock(), null, null, null));
        queue.tick(32);
        assertEquals("minecraft:birch_log", changed.join().getBlock().getTypeKey());
        assertEquals("minecraft:oak_log", resolve(landmark.getReferenceId(), 32).getBlockTypeKey());
    }

    @Test public void referencesAreLimitedToTheOriginalBindingDimensionTimeAndSession() {
        var landmark = observe(20).getLandmarks().get(0);
        String id = landmark.getReferenceId();
        assertEquals(RESOLVED, resolve(id, 20 + REFERENCE_TTL_TICKS - 1).getStatus());
        assertEquals(EXPIRED, resolve(id, 20 + REFERENCE_TTL_TICKS).getStatus());
        assertEquals(EXPIRED, resolve(id, 19).getStatus());
        assertEquals(STALE_BINDING, references.resolve(new SceneReferenceParam(id, null, 25L)).getStatus());
        var rebound = new AnirufRef(self.entity());
        assertEquals(self, rebound);
        assertEquals(STALE_BINDING, references.resolve(new SceneReferenceParam(id, rebound, 25L)).getStatus());
        var elsewhere = new AnirufRef(new EntityRef(self.uuid(), "other_dimension"));
        assertEquals(WRONG_DIMENSION, references.resolve(new SceneReferenceParam(id, elsewhere, 25L)).getStatus());
        var unknownDimension = new AnirufRef(new EntityRef(self.uuid(), ""));
        assertEquals(UNKNOWN_DIMENSION,
                references.resolve(new SceneReferenceParam(id, unknownDimension, 25L)).getStatus());
        assertEquals(UNKNOWN_REFERENCE,
                new SceneReferenceResolver().resolve(new SceneReferenceParam(id, self, 25L)).getStatus());
    }

    @Test public void missingDataAndUnknownTerrainDoNotCreateLandmarksOrGuessedDirections() {
        yaw = null;
        var otherDimension = new BlockRef("other_dimension", new Coords(3, 2, 4));
        var missingFace = new BlockRef("world", new Coords(3, 2, 4));
        var unconfirmed = new BlockRef("world", new Coords(4, 2, 4));
        fieldHits = List.of(new VisionBlockHit(missingFace, 0d, Map.of()),
                hit(unknown, 0), hit(otherDimension, 3), hit(unconfirmed, 4));
        var output = observe(35);
        assertTrue(output.getLandmarks().isEmpty());
        assertNull(output.getEntities().get(0).getDirection());
        assertNull(output.getEntities().get(1).getDirection());
        assertNotNull(output.getEntities().get(1).getReferenceId());
        assertEquals(5, inspections);
    }

    @Test public void landmarkReadsAndRetainedReferencesAreBounded() {
        var hits = new ArrayList<VisionBlockHit>();
        for (int i = 1; i <= LANDMARK_LIMIT + 2; i++) {
            var block = new BlockRef("world", new Coords(-i, 2, 1));
            landmarkTypes.put(block, "minecraft:oak_log");
            hits.add(hit(block, -i));
        }
        fieldHits = hits;
        var first = observe(1);
        assertEquals(4 + LANDMARK_LIMIT, inspections);
        assertTrue(first.isBlockLimitReached());
        assertFalse(first.isLandmarkInspectionsTruncated());
        assertEquals(LANDMARK_LIMIT, first.getLandmarks().size());
        assertEquals(AHEAD_RIGHT, first.getLandmarks().get(0).getDirection());
        String oldest = first.getLandmarks().get(0).getReferenceId();
        String latest = oldest;
        int batches = REFERENCE_LIMIT / LANDMARK_LIMIT + 1;
        for (int i = 1; i <= batches; i++) {
            latest = observe(1 + 2L * i).getLandmarks().get(0).getReferenceId();
        }
        assertEquals(UNKNOWN_REFERENCE, resolve(oldest, 2 + 2L * batches).getStatus());
        assertEquals(RESOLVED, resolve(latest, 2 + 2L * batches).getStatus());
    }

    @Test public void budgetPressureAfterCachedVisionKeepsOnlySameTickLandmarksAndDoesNotReplayTheScan() {
        var blockA = new BlockRef("world", new Coords(1, 2, 2));
        var blockB = new BlockRef("world", new Coords(2, 2, 2));
        var blockC = new BlockRef("world", new Coords(3, 2, 2));
        landmarkTypes.put(blockA, "minecraft:oak_log");
        landmarkTypes.put(blockB, "minecraft:birch_log");
        landmarkTypes.put(blockC, "minecraft:spruce_log");
        fieldHits = List.of(hit(blockA, 1), hit(blockB, 2), hit(blockC, 3));
        var warm = queue.submit(visible, new VisibleParam(RANGE, 60f, 45f, ENTITY_LIMIT, LANDMARK_LIMIT));
        var drain = queue.submit(param -> frame -> {
            assertTrue(frame.tryAcquire(frame.remaining() - 2));
            return QueryStep.ready(new EnvironmentResult(frame.tick(), null, null, null, null));
        }, new SceneObservationParam());
        var observation = controller.observeEnvironment();
        queue.tick(60);
        assertTrue(warm.isDone());
        assertTrue(drain.isDone());
        assertFalse(observation.isDone());
        assertEquals(2, inspections);

        queue.tick(61);
        assertTrue(observation.isDone());
        var result = observation.join();
        assertEquals(1, scans);
        assertEquals(60L, result.getVisionTick().longValue());
        assertEquals(61L, result.getEnvironmentTick().longValue());
        assertEquals(61L, result.getNearbyTick().longValue());
        assertTrue(result.isLandmarkInspectionsTruncated());
        assertEquals(List.of("minecraft:oak_log", "minecraft:birch_log"),
                result.getLandmarks().stream().map(SceneObservationResult.Landmark::getTypeKey).toList());
    }

    @Test public void unknownDimensionCannotIssueReferences() {
        dimensionMissing = true;
        var output = observe(40);
        assertTrue(output.getLandmarks().isEmpty());
        assertFalse(output.getEntities().isEmpty());
        output.getEntities().forEach(contact -> assertNull(contact.getReferenceId()));
    }

    private SceneObservationResult observe(long tick) {
        var reply = controller.observeEnvironment();
        queue.tick(tick);
        queue.tick(tick + 1);
        assertTrue(reply.isDone());
        return reply.join();
    }

    private SceneReferenceResult resolve(String id, long tick) {
        return references.resolve(new SceneReferenceParam(id, self, tick));
    }

    private static VisionBlockHit hit(BlockRef block, double x) {
        var point = new VecCoords(x, block.block().y() + 0.6, block.block().z());
        return new VisionBlockHit(block, Math.hypot(x, point.z()), Map.of(InteractBlockFace.NORTH, point));
    }
}
