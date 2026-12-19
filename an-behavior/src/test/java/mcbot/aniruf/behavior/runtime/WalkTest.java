package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.MoveStage.*;
import static org.junit.Assert.*;

import java.util.List;
import mcbot.aniruf.behavior.move.constant.MoveLimits;
import mcbot.aniruf.behavior.move.domain.WalkParam;
import mcbot.aniruf.behavior.move.domain.MoveResult;
import mcbot.aniruf.behavior.move.domain.MoveTicket;
import mcbot.common.domain.Coords;
import mcbot.aniruf.motion.actuate.MotionActuation;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import org.junit.Test;

public class WalkTest {
    @Test public void walksAtArbitraryAnglesAndRetainsWorldHeadingWhenLookWins() {
        for (double angle : new double[] {0, 90, -90, 180, 37, 721}) {
            try (var world = new MoveWorld()) {
                var body = world.body;
                body.yaw = 0;
                body.pitch = -10;
                var ticket = body.moves.walk(new WalkParam(angle, 2.));
                for (int tick = 0; tick < 120 && !done(ticket); tick++) {
                    var look = new MotionLookIntent();
                    look.setYaw(45f + tick * 16);
                    look.setPitch(14f);
                    body.actions.submit(new ActionOffer(900, ActionLane.LOOK, 100,
                            sink -> MotionActuation.applyLook(sink, look)));
                    body.frame();
                    body.travel();
                }
                var receipt = result(ticket);
                assertEquals(receipt.toString(), COMPLETED, receipt.getOutcome());
                assertEquals(EXECUTION, receipt.getStage());
                assertTrue(receipt.isStarted());
                assertTrue(body.turns > 0);
                assertEquals(14f, body.pitch, 0);
                double angleRad = Math.toRadians(angle);
                assertEquals(-Math.sin(angleRad) * 2, body.x - .5, .1);
                assertEquals(Math.cos(angleRad) * 2, body.z - .5, .1);
                assertEquals(2, receipt.getForwardProgress(), .081);
                assertEquals(receipt.getForwardProgress(), receipt.getActualDisplacement(), 1e-7);
                assertTrue(world.plans.isEmpty());
            }
        }
    }

    @Test public void checksTheFullFootprintAndBrakesBeforeWallsHazardsAndGaps() {
        for (String reason : List.of("BLOCK_CLEARANCE", "HAZARD", "NO_SUPPORT", "UNKNOWN_TERRAIN")) {
            try (var world = new MoveWorld()) {
                switch (reason) {
                    case "BLOCK_CLEARANCE" -> world.edits.put(new Coords(2, 64, 0), MoveWorld.STONE);
                    case "HAZARD" -> world.edits.put(new Coords(2, 63, 0), "minecraft:magma_block");
                    case "NO_SUPPORT" -> {
                        world.gaps.add(2);
                        world.gaps.add(3);
                        world.gaps.add(4);
                    }
                    case "UNKNOWN_TERRAIN" -> world.unknownColumns.add(2);
                    default -> throw new AssertionError(reason);
                }
                var body = world.body;
                var ticket = body.moves.walk(new WalkParam(0., 4.));
                for (int tick = 0; tick < 120 && !done(ticket); tick++) {
                    body.frame();
                    body.travel();
                }
                var receipt = result(ticket);
                assertEquals(receipt.toString(), PARTIAL, receipt.getOutcome());
                assertEquals(EXECUTION, receipt.getStage());
                assertEquals(reason, receipt.getStopReason());
                assertTrue(receipt.isStarted());
                assertTrue(receipt.getForwardProgress() > 0);
                assertEquals(receipt.getForwardProgress(), receipt.getActualDisplacement(), 1e-7);
                assertEquals(.5, body.z, 1e-7);
                double stoppedAt = body.x;
                for (int tick = 0; tick < 12; tick++) {
                    body.frame();
                    body.travel();
                }
                assertTrue(body.x - stoppedAt < .035);
                assertTrue(body.x < (reason.equals("NO_SUPPORT") ? 2 : 1.7));
                assertEquals(0, body.turns);
                assertTrue(world.plans.isEmpty());
            }
        }
    }

    @Test public void doesNotClaimAPushForPreventiveStopsOrWhenAnotherActionWins() {
        try (var world = new MoveWorld()) {
            var body = world.body;
            body.x = .65;
            body.horizontalCollision = true;
            world.edits.put(new Coords(1, 64, 0), MoveWorld.STONE);
            var blocked = body.moves.walk(new WalkParam(0., 1.));
            body.frame();
            var stop = result(blocked);
            assertEquals(BLOCKED, stop.getOutcome());
            assertEquals(START, stop.getStage());
            assertEquals("BLOCK_CLEARANCE", stop.getStopReason());
            assertFalse(stop.isStarted());
            assertNull(stop.getHorizontalContact());
            assertEquals(0., stop.getActualDisplacement(), 0.);
            assertTrue(body.control.neutral());

            world.edits.clear();
            var walk = body.moves.walk(new WalkParam(0., 1.));
            for (int tick = 0; tick < MoveLimits.STALL_FRAMES + 1; tick++) {
                body.actions.submit(new ActionOffer(900, ActionLane.MOVEMENT, 100, sink -> {}));
                body.frame();
                assertTrue(body.control.neutral());
                assertFalse(done(walk));
            }
            assertTrue(body.moves.cancel(walk.getId()));
            var interruptedWithoutGrant = result(walk);
            assertEquals(INTERRUPTED, interruptedWithoutGrant.getOutcome());
            assertFalse(interruptedWithoutGrant.isStarted());
            assertNull(interruptedWithoutGrant.getHorizontalContact());
            assertEquals(0, interruptedWithoutGrant.getActualDisplacement(), 0);

            var granted = body.moves.walk(new WalkParam(0., 1.));
            body.frame();
            body.travel();
            assertTrue(body.control.keepsView());
            assertTrue(body.moves.cancel(granted.getId()));
            var cancelled = result(granted);
            assertEquals(INTERRUPTED, cancelled.getOutcome());
            assertEquals("CANCELLED", cancelled.getStopReason());
            assertTrue(cancelled.isStarted());
            assertTrue(cancelled.getForwardProgress() > 0);
            body.frame();
            assertSame(AnirufTickDrivers.noOp(), body.tickDriver());
            assertFalse(body.moves.cancel(granted.getId()));
        }
    }

    @Test public void attributesContactOnlyToTheFrameFollowingAWinningWalk() {
        for (boolean immediate : new boolean[] {true, false}) {
            try (var world = new MoveWorld()) {
                var body = world.body;
                var ticket = body.moves.walk(new WalkParam(0., 2.));
                body.frame();
                assertTrue(body.control.worldMagnitude() > 0);
                body.travel();
                body.horizontalCollision = immediate;
                body.actions.submit(new ActionOffer(900, ActionLane.MOVEMENT, 100, sink -> {}));
                body.frame();
                assertTrue(body.control.neutral());
                body.horizontalCollision = !immediate;
                body.actions.submit(new ActionOffer(900, ActionLane.MOVEMENT, 100, sink -> {}));
                body.frame();
                assertTrue(body.moves.cancel(ticket.getId()));
                assertEquals(immediate ? Boolean.TRUE : null, result(ticket).getHorizontalContact());
            }
        }
    }

    @Test public void dropsPendingContactOnDriverYieldSkippedTickAndSameUuidRebind() {
        for (String interruption : List.of("yield", "skip", "rebind")) {
            try (var world = new MoveWorld()) {
                var body = world.body;
                var ticket = body.moves.walk(new WalkParam(0., 2.));
                body.frame();
                assertTrue(body.control.worldMagnitude() > 0);
                body.horizontalCollision = true;
                switch (interruption) {
                    case "yield" -> body.setTickDriver(AnirufTickDrivers.noOp());
                    case "skip" -> body.time++;
                    case "rebind" -> body.bind(body.body);
                    default -> throw new AssertionError(interruption);
                }
                body.actions.submit(new ActionOffer(900, ActionLane.MOVEMENT, 100, sink -> {}));
                body.frame();
                assertEquals(interruption.equals("rebind"), done(ticket));
                if (interruption.equals("rebind")) {
                    assertEquals(BINDING_CHANGED, result(ticket).getOutcome());
                    assertNull(result(ticket).getHorizontalContact());
                    ticket = body.moves.walk(new WalkParam(0., 2.));
                    body.frame();
                }
                assertTrue(body.moves.cancel(ticket.getId()));
                assertNull(interruption, result(ticket).getHorizontalContact());
            }
        }
    }

    @Test public void resumesTheSameLineAcrossAReplacementDriverAndTimesOutQueuedWork() {
        try (var world = new MoveWorld()) {
            var body = world.body;
            var movement = body.moves.walk(new WalkParam(0., 2.));
            for (int tick = 0; tick < 5; tick++) {
                body.frame();
                body.travel();
            }
            body.setTickDriver((self, time, sink) -> body.yaw = 90);
            for (int tick = 0; tick < 8; tick++) {
                body.frame();
                body.travel();
            }
            assertFalse(done(movement));
            body.setTickDriver(AnirufTickDrivers.noOp());
            for (int tick = 0; tick < 120 && !done(movement); tick++) {
                body.frame();
                body.travel();
            }
            var resumed = result(movement);
            assertEquals(resumed.toString(), COMPLETED, resumed.getOutcome());
            assertEquals(2, resumed.getForwardProgress(), .081);
            assertEquals(.5, body.z, 1e-7);
            assertEquals(90, body.yaw, 0);

            body.setTickDriver((self, time, sink) -> {});
            var queued = body.moves.walk(new WalkParam(0., 1.));
            for (int tick = 0; tick < MoveLimits.MOVE_TIMEOUT_TICKS; tick++) body.frame();
            var expired = result(queued);
            assertEquals(INTERRUPTED, expired.getOutcome());
            assertEquals(REQUEST, expired.getStage());
            assertEquals("TIMEOUT", expired.getStopReason());
            assertFalse(expired.isStarted());
            assertNull(expired.getActualDisplacement());
        }
    }

    @Test public void handlesTheMinimumDistanceAndRejectsInvalidNumericValues() {
        try (var world = new MoveWorld()) {
            var body = world.body;
            for (double distance : new double[] {0, -.1, .01, 5, Double.NaN, Double.POSITIVE_INFINITY}) {
                var invalid = result(body.moves.walk(new WalkParam(0., distance)));
                assertEquals(INVALID_TARGET, invalid.getOutcome());
                assertNull(invalid.getRequestedDistance());
            }
            assertEquals(INVALID_TARGET, result(body.moves.walk(new WalkParam(Double.NaN, 1.))).getOutcome());
            var shortWalk = body.moves.walk(new WalkParam(0., MoveLimits.MIN_WALK_DISTANCE));
            for (int tick = 0; tick < 120 && !done(shortWalk); tick++) {
                body.frame();
                body.travel();
            }
            assertEquals(COMPLETED, result(shortWalk).getOutcome());
            assertEquals(MoveLimits.MIN_WALK_DISTANCE, body.x - .5, .025);
        }
    }

    private static boolean done(MoveTicket ticket) {
        return ticket.getCompletion().toCompletableFuture().isDone();
    }

    private static MoveResult result(MoveTicket ticket) {
        assertTrue("Expected a completed ticket", done(ticket));
        return ticket.getCompletion().toCompletableFuture().join();
    }
}
