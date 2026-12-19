package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.MoveStage.*;
import static mcbot.aniruf.behavior.move.enums.WalkDirection.FORWARD;
import static mcbot.aniruf.behavior.runtime.MoveMcpControllerTest.drive;
import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.REFERENCE_TTL_TICKS;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.aniruf.behavior.move.domain.WalkResult;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.scene.domain.SceneObservationResult;
import mcbot.aniruf.perception.scene.mcp.SceneMcpController;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryResult;
import mcbot.platform.api.world.entities.domain.WorldEntityRefEntry;
import org.junit.Test;

public class MoveGoalTest {
    private static final Vec3d START = new Vec3d(.5, 64, .5);
    private static final Coords LANDMARK = new Coords(5, 64, 0);

    @Test public void selectsAndExecutesOneBoundedPathInTheRequestedSector() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            world.edits.put(new Coords(1, 64, 0), MoveWorld.STONE);
            world.edits.put(new Coords(1, 65, 0), MoveWorld.STONE);
            var move = new MoveMcpController(body.moves, Runnable::run);
            var exploring = move.moveTo(null, null, null, true, 4., FORWARD, null, null);
            // At submission yaw faces east. Before planning turn west.
            body.yaw = 90;
            drive(body, exploring);
            var result = exploring.join();
            assertEquals(result.toString(), ARRIVED, result.getOutcome());
            var target = result.getSelectedTarget().subtract(START);
            assertTrue(target.x() >= 1.8);
            assertTrue(Math.abs(target.z()) <= target.x());
            assertTrue(target.horizontal().length() <= 4);
            assertEquals(START.x() + target.x(), body.x, .15);
            assertEquals(START.z() + target.z(), body.z, .15);
            assertEquals(1, world.plans.size());
            var selection = world.plans.get(0).getSelection();
            assertEquals(START, selection.getFrozenOrigin());
            assertEquals(4., selection.getRadius(), 0);
            assertEquals(8., selection.getMaxCost(), 0);
            assertEquals(.75, selection.getDirection().getMaxReverseDisplacement(), 0);
            assertNull(world.plans.get(0).getTarget());
            assertEquals(new RoutePolicy(2, 0, 0., 0.), world.plans.get(0).getPolicy());
            assertTrue(body.diagnostics.stream().anyMatch(line -> line.contains("status=REACHED blocked=BLOCK_CLEARANCE")));
            assertNull(result.getStopReason());
        }
    }

    @Test public void exploresWithoutDirectionAndDoesNotSubstituteAWrongSector() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            for (int z = -4; z <= 4; z++) {
                for (int y = 64; y <= 66; y++) world.edits.put(new Coords(1, y, z), MoveWorld.STONE);
            }
            var move = new MoveMcpController(body.moves, Runnable::run);
            var directed = move.moveTo(null, null, null, true, 3., FORWARD, null, null);
            drive(body, directed);
            assertEquals(UNREACHABLE, directed.join().getOutcome());
            assertEquals(SEARCH, directed.join().getStage());
            assertFalse(directed.join().isStarted());

            var free = move.moveTo(null, null, null, true, null, null, null, null);
            drive(body, free);
            assertEquals(free.join().toString(), ARRIVED, free.join().getOutcome());
            assertTrue(free.join().getActualDisplacement() >= 1.35);
            assertTrue(free.join().getSelectedTarget().x() <= .5);
            assertNull(world.plans.get(1).getSelection().getDirection());
        }
    }

    @Test public void followsAStaticLandmarkAcrossAViewChangeAndChecksItsTypeAgain() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            world.edits.put(LANDMARK, "minecraft:oak_log");
            var id = observe(world, null).getLandmarks().get(0).getReferenceId();
            body.yaw = 90;
            var move = new MoveMcpController(body.moves, Runnable::run);
            var go = near(move, id);
            drive(body, go);
            var result = go.join();
            assertEquals(result.toString(), ARRIVED, result.getOutcome());
            assertTrue(body.x > 3);
            assertTrue(body.x < 5);
            var anchor = world.plans.get(0).getSelection().getAnchor().getAnchor();
            assertEquals(new Vec3d(5, 64.6, .5), anchor);
            assertEquals(1, world.plans.size());

            world.edits.put(LANDMARK, "minecraft:birch_log");
            var changed = near(move, id);
            body.frame();
            assertReferenceFailure(changed, "REFERENCE_CHANGED");
            assertEquals(1, world.plans.size());
        }
    }

    @Test public void crossesAGapToASelectedLandingInTheReferenceRadius() throws Exception {
        try (var world = new MoveWorld()) {
            world.gaps.addAll(List.of(1, 2));
            var ref = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
            world.body.entityPositions.put(ref, VecCoords.of(5.5, 64, .5));
            var id = observe(world, ref).getEntities().get(0).getReferenceId();
            var result = near(new MoveMcpController(world.body.moves, Runnable::run), id);
            GapMoveTest.cross(world, result, 3.5);
            assertEquals(ARRIVED, result.join().getOutcome());
            assertEquals(3.5, result.join().getSelectedTarget().x(), .35);
            assertEquals(.5, result.join().getSelectedTarget().z(), .15);
            assertTrue(world.body.x >= 3.2);
        }
    }

    @Test public void rereadsEntityAndRejectsLandingOutsideItsCurrentRadius() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var ref = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
            body.entityPositions.put(ref, VecCoords.of(4.5, 64, .5));
            var id = observe(world, ref).getEntities().get(0).getReferenceId();
            body.entityPositions.put(ref, VecCoords.of(6.5, 64, .5));
            var move = new MoveMcpController(body.moves, Runnable::run);
            var near = near(move, id);
            for (int tick = 0; tick < 200 && body.control.neutral() && !near.isDone(); tick++) {
                body.frame();
                body.travel();
                if (body.control.neutral()) Thread.sleep(1);
            }
            assertFalse(near.isDone());
            var plannedAnchor = world.plans.get(0).getSelection().getAnchor().getAnchor();
            assertEquals(new Vec3d(6.5, 64, .5), plannedAnchor);
            body.entityPositions.put(ref, VecCoords.of(7, 64, 2.5));
            drive(body, near);
            var stopped = near.join();
            assertEquals(stopped.toString(), REFERENCE_INVALID, stopped.getOutcome());
            assertEquals("REFERENCE_OUT_OF_RANGE", stopped.getStopReason());
            assertTrue(stopped.isStarted());
            assertNotNull(stopped.getSelectedTarget());
            assertEquals(1, world.plans.size());

            body.entityPositions.remove(ref);
            var vanished = near(move, id);
            body.frame();
            assertReferenceFailure(vanished, "REFERENCE_CHANGED");
        }
    }

    @Test public void rejectsAChangedReferenceBeforeRetryingABlockedRoute() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            world.edits.put(LANDMARK, "minecraft:oak_log");
            var id = observe(world, null).getLandmarks().get(0).getReferenceId();
            var move = new MoveMcpController(body.moves, Runnable::run);
            var completion = near(move, id);
            for (int i = 0; i < 200 && body.x < .8 && !completion.isDone(); i++) {
                body.frame();
                body.travel();
                if (body.control.neutral()) Thread.sleep(1);
            }
            assertTrue(body.x >= .8);
            assertFalse(completion.isDone());
            world.edits.put(new Coords(2, 64, 0), MoveWorld.STONE);
            world.edits.put(new Coords(2, 65, 0), MoveWorld.STONE);
            world.edits.put(LANDMARK, "minecraft:birch_log");
            drive(body, completion);
            var result = completion.join();
            assertEquals(result.toString(), REFERENCE_INVALID, result.getOutcome());
            assertEquals("REFERENCE_CHANGED", result.getStopReason());
            assertEquals(1, world.plans.size());
        }
    }

    @Test public void selectsAOneBlockEntityRadiusAndAcceptsFeetAlreadyAtItsBoundary() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var ref = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
            body.entityPositions.put(ref, VecCoords.of(4.5, 64, .5));
            var id = observe(world, ref).getEntities().get(0).getReferenceId();
            var move = new MoveMcpController(body.moves, Runnable::run);
            var approach = move.moveTo(null, null, null, null, 1., null, null, id);
            drive(body, approach);
            var result = approach.join();
            assertEquals(result.toString(), ARRIVED, result.getOutcome());
            assertEquals(new Vec3d(3.5, 64, .5), result.getSelectedTarget());
            assertTrue(Math.hypot(body.x - 4.5, body.z - .5) <= 1);
            assertTrue(result.isStarted());

            body.x = 3.5;
            body.z = .5;
            body.vx = 0;
            body.vz = 0;
            var alreadyNear = move.moveTo(null, null, null, null, 1., null, null, id);
            drive(body, alreadyNear);
            var instant = alreadyNear.join();
            assertEquals(instant.toString(), ARRIVED, instant.getOutcome());
            assertEquals(EXECUTION, instant.getStage());
            assertFalse(instant.isStarted());
            assertEquals(0, instant.getActualDisplacement(), 0);
        }
    }

    @Test public void rejectsExpiredCrossDimensionAndSameUuidReboundReferences() {
        try (var world = new MoveWorld()) {
            var body = world.body;
            world.edits.put(LANDMARK, "minecraft:oak_log");
            var id = observe(world, null).getLandmarks().get(0).getReferenceId();
            var move = new MoveMcpController(body.moves, Runnable::run);
            body.time += REFERENCE_TTL_TICKS;
            var expired = near(move, id);
            body.frame();
            assertReferenceFailure(expired, "EXPIRED");

            var fresh = observe(world, null).getLandmarks().get(0).getReferenceId();
            body.bind(body.body);
            var stale = near(move, fresh);
            body.frame();
            assertReferenceFailure(stale, "STALE_BINDING");

            body.bind(new EntityRef(body.body.uuid(), "new_dimension"));
            var wrongDimension = near(move, fresh);
            body.frame();
            assertReferenceFailure(wrongDimension, "WRONG_DIMENSION");
            assertTrue(world.plans.isEmpty());
        }
    }

    private static CompletableFuture<WalkResult> near(MoveMcpController move, String id) {
        assertNotNull(id);
        return move.moveTo(null, null, null, null, 2., null, null, id);
    }

    private static void assertReferenceFailure(CompletableFuture<WalkResult> reply, String reason) {
        var result = reply.join();
        assertEquals(result.toString(), REFERENCE_INVALID, result.getOutcome());
        assertEquals(GOAL, result.getStage());
        assertEquals(reason, result.getStopReason());
        assertFalse(result.isStarted());
    }

    /** Real scene tool and shared resolver, with a deterministic vision frame and nearby entity port. */
    static SceneObservationResult observe(MoveWorld world, EntityRef contact) {
        var body = world.body;
        var posture = new PostureQuery(body, world);
        var vision = new VisionQuery(param -> {
            var eye = body.read(body.body).view().orElseThrow().eyePosition();
            var hit = new VisionBlockHit(new BlockRef(WalkSession.WORLD, LANDMARK), 4.5,
                    Map.of(InteractBlockFace.WEST, new VecCoords(5, 64.6, .5)));
            var hits = contact == null ? List.<VisionEntityHit>of()
                    : List.of(new VisionEntityHit(contact, 4.0, body.entityPositions.get(contact)));
            return new VisionQueryResult(eye, body.yaw, body.pitch, Optional.empty(), hits,
                    world.edits.containsKey(LANDMARK) ? List.of(hit) : List.of());
        });
        var queries = new PerceptionQueries(posture, vision, param -> new WorldEntitiesQueryResult(
                contact == null ? List.of() : List.of(new WorldEntityRefEntry(contact,
                        Optional.of(body.entityPositions.get(contact))))), body, world, world);
        var scene = new SceneMcpController(body.queries, queries.getScene(), body.references);
        var observed = scene.observeEnvironment();
        body.frame();
        body.frame();
        assertTrue(observed.isDone());
        return observed.join();
    }
}
