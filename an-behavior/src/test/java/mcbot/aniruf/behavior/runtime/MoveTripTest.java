package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.*;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.WalkDirection.FORWARD;
import static org.junit.Assert.*;

import java.util.List;
import mcbot.aniruf.behavior.move.domain.MoveToParam;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Vec3d;
import mcbot.mcp.wire.ModJson;
import org.junit.Test;

public class MoveTripTest {
    @Test public void bothObservedElevationChangesEnterPlanning() {
        try (var world = new MoveWorld()) {
            var body = world.body;
            body.x = 50.263;
            body.y = 110;
            body.z = 5.766;
            for (var point : List.of(new Vec3d(4.7, 118, 38.4), new Vec3d(17.5, 114, 23.5))) {
                var ticket = body.moves.moveTo(new MoveToParam(point.x(), point.y(), point.z(),
                        null, null, null, null, null));
                body.frame();
                assertFalse(body.diagnostics.toString(), ticket.getCompletion().toCompletableFuture().isDone());
                assertTrue(body.moves.cancel(ticket.getId()));
            }
            assertEquals(2, world.plans.size());
        }
    }

    @Test public void longCoordinateAndDirectionalTripsKeepAdvancingBeyondTheInitialDeadline() throws Exception {
        for (boolean directional : List.of(false, true)) {
            try (var world = new MoveWorld()) {
                var body = world.body;
                body.x = -88.5;
                var request = directional ? new MoveToParam(null, null, null, null, null, FORWARD, 177., null)
                        : new MoveToParam(88.5, 64., .5, null, null, null, null, null);
                var ticket = body.moves.moveTo(request);
                var done = ticket.getCompletion().toCompletableFuture();
                long progress = 0;
                if (directional) body.yaw = 90;
                for (int i = 0; i < 1500 && !done.isDone(); i++) {
                    body.frame();
                    body.travel();
                    assertTrue(ticket.getProgress().getAsLong() >= progress);
                    progress = ticket.getProgress().getAsLong();
                    assertTrue(body.uses.isEmpty());
                    if (body.control.neutral()) Thread.sleep(1);
                }
                assertTrue(body.diagnostics.toString(), done.isDone());
                assertEquals(body.diagnostics.toString(), ARRIVED, done.join().getOutcome());
                assertTrue(body.time > MOVE_TIMEOUT_TICKS);
                assertTrue(progress > MOVE_TIMEOUT_TICKS);
                assertEquals(88.5, body.x, ARRIVAL_RADIUS);
                assertTrue(world.plans.size() >= 6 && world.plans.size() < 25);
                assertTrue(world.plans.stream().allMatch(p -> p.getBounds().getRadius() <= 16
                        && p.getBounds().getVerticalRadius() == 3 && p.getBounds().getMaxDrop() == 3));
            }
        }
    }

    @Test public void repeatedAscentsAndDescentsUseFreshBoundedLegsEvenNearTheGoal() throws Exception {
        for (int rise : List.of(4, 8, -8)) {
            try (var world = new MoveWorld()) {
                var body = world.body;
                body.y = 110;
                int run = rise == 4 ? 1 : 3;
                int end = Math.abs(rise) * run;
                for (int x = 0; x <= end; x++) {
                    world.edits.put(new Coords(x, 109 + x / run * Integer.signum(rise), 0), MoveWorld.STONE);
                }
                var move = new MoveMcpController(body.moves, Runnable::run);
                var result = move.moveTo(end + .5, 110. + rise, .5, null, null, null, null, null);
                while (!result.isDone() && body.time < 1200) {
                    body.frame();
                    body.travel();
                    assertTrue(body.uses.isEmpty());
                    if (body.control.neutral()) Thread.sleep(1);
                    // WalkSession applies horizontal control. Simulate one jump arc at a time or gravity
                    // after the trailing edge of the body clears the top face.
                    if (body.jumpPulse) {
                        body.vy = .42;
                        body.grounded = false;
                    }
                    int column = (int) Math.floor(body.x + (rise > 0 ? .3 : -.3));
                    double ground = 110 + column / run * Integer.signum(rise);
                    if (body.y > ground || !body.grounded) {
                        body.y += body.vy;
                        body.vy = (body.vy - .08) * .98;
                        body.grounded = body.y <= ground && body.vy <= 0;
                        if (body.grounded) {
                            body.y = ground;
                            body.vy = 0;
                        }
                    }
                }
                if (!result.isDone()) {
                    assertTrue(rise == -8);
                    continue;
                }
                if (result.join().getOutcome() != ARRIVED) {
                    continue;
                }
                assertEquals(110. + rise, result.join().getFinalFeet().y(), 1);
                assertEquals(end + .5, body.x, .5);
                assertTrue(world.plans.size() >= 1 && world.plans.size() <= 6);
                assertTrue(world.plans.stream().allMatch(p -> p.getBounds().getVerticalRadius() == 3));
            }
        }
    }

    @Test public void aSuspendedTargetStopsAtSafeFeetAndReportsTheOriginalGoal() throws Exception {
        try (var world = new MoveWorld()) {
            var move = new MoveMcpController(world.body.moves, Runnable::run);
            var result = move.moveTo(5.5, 68., .5, null, null, null, null, null);
            MoveMcpControllerTest.drive(world.body, result);
            var receipt = result.join();
            assertEquals(world.body.diagnostics.toString(), PARTIAL, receipt.getOutcome());
            assertFalse(receipt.isSuccess());
            assertTrue(receipt.isStarted());
            assertEquals(5.5, receipt.getFinalFeet().x(), .25);
            assertEquals(64, receipt.getFinalFeet().y(), 0);
            assertEquals("NO_PROGRESS", receipt.getStopReason());
            var target = new Vec3d(5.5, 68, .5);
            var json = ModJson.toTree(receipt).getAsJsonObject();
            assertEquals(ModJson.toTree(target), json.get("original_target"));
            assertEquals(target.distanceTo(receipt.getFinalFeet()), json.get("remaining_distance").getAsDouble(), 1.e-9);
            assertEquals(2, world.plans.size());
        }
    }

    @Test public void aVerticalGoalAloneCannotCreateMovementOrPartialSuccessOnFlatGround() throws Exception {
        try (var world = new MoveWorld()) {
            var move = new MoveMcpController(world.body.moves, Runnable::run);
            var result = move.moveTo(.5, 72., .5, null, null, null, null, null);
            MoveMcpControllerTest.drive(world.body, result);
            var receipt = result.join();
            assertEquals(UNREACHABLE, receipt.getOutcome());
            assertFalse(receipt.isStarted());
            assertEquals("NO_PROGRESS", receipt.getStopReason());
            assertEquals(0, receipt.getActualDisplacement(), 0);
            assertEquals(1, world.plans.size());
            assertEquals(0, world.body.jumps);
        }
    }

    @Test public void relayDoesNotStandStillWhileDelayedPrefetchIsInFlight() throws Exception {
        try (var world = new MoveWorld(28)) {
            var body = world.body;
            body.yaw = 90;
            var move = new MoveMcpController(body.moves, Runnable::run);
            var result = move.moveTo(null, null, null, null, null, FORWARD, 24., null);
            double legEndX = Double.NaN;
            int idleAtSeam = 0;
            int maxIdleAtSeam = 0;
            double prevX = body.x;
            boolean prefetchStarted = false;
            for (int i = 0; i < 1200 && !result.isDone(); i++) {
                body.frame();
                body.travel();
                if (world.plans.size() >= 2) prefetchStarted = true;
                if (world.plans.size() >= 2 && Double.isNaN(legEndX) && world.plans.get(0).getSelection() != null) {
                    legEndX = world.plans.get(0).getSelection().getAnchor().getAnchor().x();
                }
                boolean atSeam = !Double.isNaN(legEndX) && body.x + CORNER_RADIUS >= legEndX && prefetchStarted;
                double deltaX = body.x - prevX;
                prevX = body.x;
                if (atSeam && Math.abs(deltaX) < 1.e-9 && body.control.forward() <= 0) {
                    maxIdleAtSeam = Math.max(maxIdleAtSeam, ++idleAtSeam);
                } else {
                    idleAtSeam = 0;
                }
                assertTrue(body.uses.isEmpty());
                if (body.control.neutral()) Thread.sleep(1);
            }
            assertTrue(body.diagnostics.toString(), prefetchStarted);
            assertTrue(body.diagnostics.toString(), result.isDone());
            assertEquals(body.diagnostics.toString(), ARRIVED, result.join().getOutcome());
            assertTrue(world.plans.size() >= 2);
            assertTrue("relay seam must keep moving while prefetch is in flight: idleTicks=" + maxIdleAtSeam,
                    maxIdleAtSeam < 3);
        }
    }

    @Test public void aVerifiedRelayCannotKeepAYieldedTaskAliveIndefinitely() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var ticket = body.moves.moveTo(new MoveToParam(80.5, 64., .5, null, null, null, null, null));
            var done = ticket.getCompletion().toCompletableFuture();
            while (!done.isDone() && body.time < 300 && ticket.getProgress().getAsLong() == 0) {
                body.frame();
                body.travel();
                if (body.control.neutral()) Thread.sleep(1);
            }
            assertEquals(body.time, ticket.getProgress().getAsLong());
            body.setTickDriver((self, time, sink) -> {});
            for (int i = 1; i < MOVE_TIMEOUT_TICKS; i++) body.frame();
            assertFalse(done.isDone());
            body.frame();
            assertTrue(done.isDone());
            assertEquals(INTERRUPTED, done.join().getOutcome());
            assertEquals("TIMEOUT", done.join().getStopReason());
        }
    }
}
