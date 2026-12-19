package mcbot.aniruf.behavior.runtime;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.aniruf.behavior.exception.BehaviorException;
import mcbot.aniruf.behavior.move.domain.WalkParam;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.aniruf.perception.look.LookControl;
import mcbot.aniruf.perception.look.domain.LookAtParam;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.PlayerRef;
import org.junit.Test;

public class LookControlTest {
    private static final PlayerRead NO_PLAYERS = new PlayerRead() {
        @Override public boolean online(PlayerRef player) { return false; }
        @Override public EntitySnapshot read(PlayerRef player) { throw new AssertionError(); }
    };

    private static LookControl<LookAtResult> control(WalkSession body) {
        return body.looks.lookControl(NO_PLAYERS, Runnable::run);
    }

    private static LookAtParam angles(double yaw, double pitch) {
        return new LookAtParam(yaw, pitch, null, null, null, null);
    }

    private static LookAtParam reference(String id) {
        return new LookAtParam(null, null, null, null, null, id);
    }

    private static SceneObservationFrame frame(WalkSession body) {
        return new SceneObservationFrame((long) body.time, body.read(body.body).view().orElseThrow().eyePosition(),
                body.yaw, body.pitch);
    }

    private static void checkFailure(CompletableFuture<?> result, String reason) {
        assertTrue(result.isDone());
        var cause = assertThrows(CompletionException.class, result::join).getCause();
        assertEquals("behavior.look." + reason, ((BehaviorException) cause).getCode());
    }

    private static LookAtResult complete(WalkSession body, LookAtParam target) {
        var result = control(body).observe(target, CompletableFuture::completedFuture);
        for (int i = 0; i < 60 && !result.isDone(); i++) body.frame();
        assertTrue(result.isDone());
        return result.join();
    }

    @Test public void readsBackAnglesBeforeStartingAndHoldsTheViewThroughASlicedSurvey() {
        for (double yaw : List.of(106d, -90d, 180d, 0d)) {
            try (var world = new MoveWorld()) {
                var body = world.body;
                body.yaw = -286;
                body.pitch = 3;
                var request = angles(yaw, -32);
                int[] samples = {0};
                var result = control(body).observe(request, view -> {
                    assertEquals(body.yaw, view.getYaw(), 0);
                    assertEquals(body.pitch, view.getPitch(), 0);
                    assertEquals(0, Math.IEEEremainder(body.yaw + 286 - yaw, 360), .001);
                    assertEquals(-29, body.pitch, .001);
                    return body.queries.submit(param -> frame -> {
                        assertEquals(view.getYaw(), body.yaw, .001);
                        assertEquals(view.getPitch(), body.pitch, .001);
                        return ++samples[0] < 16 ? QueryStep.defer() : QueryStep.ready(view);
                    }, request);
                });
                for (int tick = 0; tick < 70 && !result.isDone(); tick++) {
                    float before = body.yaw, pitch = body.pitch;
                    body.frame();
                    assertTrue(Math.abs(body.yaw - before) <= 11.001);
                    assertTrue(Math.abs(body.pitch - pitch) <= 6.001);
                    assertTrue(body.control.neutral());
                    assertFalse(body.jumpPulse);
                    assertEquals(body.time, body.turns);
                }
                assertTrue(result.isDone());
                assertTrue(result.join().isTurned());
                assertEquals(16, samples[0]);
                assertSame(AnirufTickDrivers.noOp(), body.tickDriver());
                int turns = body.turns;
                body.frame();
                assertEquals(turns, body.turns);
                assertEquals(result.join().getYaw(), body.yaw, .001);
                assertTrue(world.plans.isEmpty());
                System.out.printf("requestedYaw=%s actualYaw=%s pitch=%s alignedTick=%d samples=%d turns=%d%n",
                        yaw, body.yaw, body.pitch, turns - samples[0] + 1, samples[0], turns);
            }
        }
    }

    @Test public void distinguishesAlignedAndValidatesCoordinatesAndTargetsBeforeTurning() {
        try (var world = new MoveWorld()) {
            var body = world.body;
            for (var invalid : List.of(new LookAtParam(), angles(Double.NaN, 0), angles(0, -91),
                    new LookAtParam(null, null, 1., null, 3., null),
                    new LookAtParam(null, 5., 1., 2., 3., null),
                    new LookAtParam(null, null, .5, 65.6, .5, null),
                    new LookAtParam(null, null, 1., Double.POSITIVE_INFINITY, 3., null),
                    new LookAtParam(null, null, 1., 2., 3., "obs_x"), reference(" "))) {
                checkFailure(control(body).observe(invalid, CompletableFuture::completedFuture), "invalid_target");
            }
            assertEquals(0, body.turns);
            assertFalse(complete(body, angles(0, 0)).isTurned());
            var up = complete(body, new LookAtParam(null, null, .5, 68., .5, null));
            assertEquals(-90, up.getPitch(), .001);
            assertEquals(-90, up.getYaw(), .001);
            var diagonal = complete(body, new LookAtParam(null, null, .5, 67.6, 2.5, null));
            assertEquals(-45, diagonal.getPitch(), .001);
            assertEquals(0, diagonal.getYaw(), .001);
        }
    }

    @Test public void verifiesObservedBlocksAndTracksALiveEntityUntilAligned() {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var self = body.bound().orElseThrow();
            var cell = new BlockRef(WalkSession.WORLD, new Coords(0, 65, 3));
            world.edits.put(cell.block(), MoveWorld.STONE);
            var id = body.references.landmark(self, frame(body), new VecCoords(.5, 65.6, 3.),
                    cell, MoveWorld.STONE);
            assertEquals(0, complete(body, reference(id)).getYaw(), .001);
            world.edits.clear();
            checkFailure(control(body).observe(reference(id), CompletableFuture::completedFuture), "reference_changed");
            var sheep = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
            body.entityPositions.put(sheep, new VecCoords(4.5, 65.6, .5));
            var ref = reference(body.references.entity(self, frame(body), sheep));
            var result = control(body).observe(ref, CompletableFuture::completedFuture);
            body.frame();
            body.entityPositions.put(sheep, new VecCoords(-3.5, 65.6, .5));
            for (int i = 0; i < 50 && !result.isDone(); i++) body.frame();
            assertTrue(result.isDone());
            assertEquals(90, result.join().getYaw(), .001);
            body.time += 1200;
            checkFailure(control(body).observe(ref, CompletableFuture::completedFuture), "reference_EXPIRED");
            body.bind(body.body);
            checkFailure(control(body).observe(ref, CompletableFuture::completedFuture), "reference_STALE_BINDING");
        }
    }

    @Test public void playerReferenceUsesPlayerEyesAndNeverWrapsSelf() {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var other = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
            var self = body.bound().orElseThrow();
            PlayerRead players = new PlayerRead() {
                @Override public boolean online(PlayerRef player) {
                    assertEquals(other, player.entity());
                    return true;
                }
                @Override public EntitySnapshot read(PlayerRef player) {
                    var base = body.read(body.body);
                    var eyes = new EntityView(0, 0, new VecCoords(.5, 66.6, 1.5), Optional.empty(), Optional.empty());
                    return new EntitySnapshot(other, true, base.placement(),
                            new EntityIdentity(other.uuid(), "Alice", "minecraft:player"),
                            base.kinematics(), Optional.of(eyes), Optional.empty());
                }
            };
            LookControl<LookAtResult> control = body.looks.lookControl(players, Runnable::run);
            var invalid = reference(body.references.entity(self, frame(body), body.body));
            checkFailure(control.observe(invalid, CompletableFuture::completedFuture), "reference_changed");
            var target = reference(body.references.entity(self, frame(body), other));
            var result = control.observe(target, CompletableFuture::completedFuture);
            for (int i = 0; i < 50 && !result.isDone(); i++) body.frame();
            assertTrue(result.isDone());
            assertEquals(-45, result.join().getPitch(), .001);
            assertEquals(0, result.join().getYaw(), .001);
        }
    }

    @Test public void blockedWritesNeverBecomeAlignmentAndTimedOutTurnsStopWriting() {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var done = control(body).observe(angles(40, 0), view -> { throw new AssertionError(); });
            for (int i = 0; i < 60 && !done.isDone(); i++) {
                body.frame();
                body.yaw = -90;
            }
            checkFailure(done, "turn_timeout");
            assertSame(AnirufTickDrivers.noOp(), body.tickDriver());
            int turns = body.turns;
            body.frame();
            assertEquals(turns, body.turns);
        }
    }

    @Test public void abortsHeldSurveyOnControlLossRebindingTimeoutOrShutdown() {
        for (String reason : List.of("control_lost", "view_lost", "binding_changed", "closed", "survey_timeout", "movement_started")) {
            try (var world = new MoveWorld()) {
                var body = world.body;
                var sample = new CompletableFuture<LookAtResult>();
                var started = new AtomicReference<LookAtResult>();
                var result = control(body).observe(angles(0, 0), pose -> {
                    started.set(pose);
                    return sample;
                });
                body.frame();
                assertNotNull(started.get());
                int turns = body.turns;
                switch (reason) {
                    case "control_lost" -> body.actions.submit(new ActionOffer(900, ActionLane.LOOK, 100, sink -> {}));
                    case "view_lost" -> body.pitch = 10;
                    case "binding_changed" -> body.bind(body.body);
                    case "closed" -> body.behavior.close();
                    case "movement_started" -> body.moves.walk(new WalkParam(0., 1.));
                    default -> { }
                }
                for (int i = 0; i < 25 && !result.isDone(); i++) body.frame();
                checkFailure(result, reason);
                assertTrue(sample.isCancelled());
                if (!reason.equals("survey_timeout")) assertEquals(turns, body.turns);
                assertFalse(sample.complete(started.get()));
            }
        }
    }

    @Test public void cancellationFromAWorkerReleasesOnlyOnServerAndCancelsTheOriginalFuture() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var queue = new ConcurrentLinkedQueue<Runnable>();
            LookControl<LookAtResult> control = body.looks.lookControl(NO_PLAYERS, queue::add);
            var sample = new CompletableFuture<LookAtResult>();
            var result = control.observe(angles(0, 0), pose -> sample);
            body.frame();
            assertTrue(CompletableFuture.supplyAsync(() -> result.cancel(false)).get());
            assertFalse(sample.isDone());
            queue.remove().run();
            assertTrue(sample.isCancelled());
            assertSame(AnirufTickDrivers.noOp(), body.tickDriver());
            body.frame();
            assertEquals(1, body.turns);
        }
    }

    @Test public void doesNotStealAThirdPartyDriverOrInterruptAWalk() {
        try (var world = new MoveWorld()) {
            var body = world.body;
            AnirufTickDriver other = (self, time, sink) -> {};
            body.setTickDriver(other);
            checkFailure(control(body).observe(angles(20, 0), CompletableFuture::completedFuture), "busy");
            assertSame(other, body.tickDriver());
            body.setTickDriver(AnirufTickDrivers.noOp());
            var sample = new CompletableFuture<LookAtResult>();
            var held = control(body).observe(angles(0, 0), pose -> sample);
            body.frame();
            body.setTickDriver(AnirufTickDrivers.noOp());
            body.frame();
            checkFailure(held, "control_lost");
            assertTrue(sample.isCancelled());
            var walk = body.moves.walk(new WalkParam(0., 1.));
            checkFailure(control(body).observe(angles(20, 0), CompletableFuture::completedFuture), "busy");
            body.frame();
            assertFalse(walk.getCompletion().toCompletableFuture().isDone());
            assertEquals(1, body.turns);
        }
    }
}
