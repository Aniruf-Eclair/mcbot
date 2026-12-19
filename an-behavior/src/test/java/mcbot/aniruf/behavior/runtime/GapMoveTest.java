package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.MAX_GAP;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.WalkDirection.FORWARD;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.behavior.move.domain.WalkResult;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Vec3d;
import org.junit.Test;

public class GapMoveTest {
    @Test public void publicMoveJumpsOneOrTwoEmptyCellsAndReachesTheRequestedFeet() throws Exception {
        for (int width : List.of(1, 2)) {
            try (var world = new MoveWorld()) {
                for (int x = 1; x <= width; x++) world.gaps.add(x);
                world.put(0, MoveWorld.STONE, 20);
                var result = exact(world, 5.25);
                cross(world, result, 5.25);
                assertEquals(ARRIVED, result.join().getOutcome());
                assertEquals(1, world.plans.size());
                assertEquals(20, world.stock.getOccupiedSlots().get(0).getStack().getCount());
            }
        }
    }

    @Test public void directionAndRelayKeepTheSameJumpPolicyThroughToTheExactTarget() throws Exception {
        for (double distance : List.of(7., 24.)) {
            try (var world = new MoveWorld()) {
                world.gaps.addAll(List.of(3, 4));
                var move = new MoveMcpController(world.body.moves, Runnable::run);
                var result = move.moveTo(null, null, null, null, null, FORWARD, distance, null);
                cross(world, result, .5 + distance);
                assertEquals(ARRIVED, result.join().getOutcome());
                assertEquals(distance > 16 ? 2 : 1, world.plans.size());
                assertEquals(distance > 16, world.plans.get(0).getSelection() != null);
                assertEquals(.5 + distance, world.plans.get(world.plans.size() - 1).getTarget().x(), 1.e-8);
            }
        }
    }

    @Test public void directedExplorationSelectsAReachableBankWithinItsBudget() throws Exception {
        try (var world = new MoveWorld()) {
            world.gaps.addAll(List.of(1, 2));
            var move = new MoveMcpController(world.body.moves, Runnable::run);
            var result = move.moveTo(null, null, null, true, 5., FORWARD, null, null);
            cross(world, result, 3.5);
            assertEquals(ARRIVED, result.join().getOutcome());
            assertEquals(new Vec3d(3.5, 64, .5), result.join().getSelectedTarget());
        }
    }

    @Test public void relayCanStopBeforeAGapWhoseLandingRunwayIsOutsideTheFirstSample() throws Exception {
        try (var world = new MoveWorld()) {
            world.gaps.addAll(List.of(13, 14));
            var move = new MoveMcpController(world.body.moves, Runnable::run);
            var result = move.moveTo(null, null, null, null, null, FORWARD, 24., null);
            cross(world, result, 24.5);
            assertEquals(ARRIVED, result.join().getOutcome());
            assertEquals(2, world.plans.size());
            assertEquals(24.5, world.plans.get(1).getTarget().x(), 1.e-8);
            assertTrue(world.body.diagnostics.stream().anyMatch(s -> s.contains("event=route attempt=2 ")
                    && s.contains("PARKOUR@")));
        }
    }

    @Test public void cannotJumpOverWideUnknownOrLowGapsOrWithoutBothRunways() throws Exception {
        for (String problem : List.of("wide", "unknown", "low", "launch", "landing")) {
            try (var world = new MoveWorld()) {
                world.gaps.addAll(List.of(1, 2));
                switch (problem) {
                    case "wide" -> world.gaps.add(3);
                    case "unknown" -> world.unknownColumns.add(1);
                    case "low" -> {
                        for (int z = -10; z <= 10; z++) world.edits.put(new Coords(1, 66, z), MoveWorld.STONE);
                    }
                    case "launch" -> world.gaps.add(-2);
                    case "landing" -> world.gaps.add(5);
                }
                var result = exact(world, problem.equals("wide") ? 4.5 : 3.5);
                MoveMcpControllerTest.drive(world.body, result);
                assertFalse(problem, result.join().isSuccess());
                assertFalse(problem, result.join().isStarted());
                assertEquals(0, world.body.jumps);
                assertEquals(1, world.plans.size());
            }
        }
    }

    @Test public void rechecksBothBanksAndRunwaysBetweenArmingAndTakeoff() throws Exception {
        for (int missing : List.of(-2, 0, 3, 5)) {
            try (var world = new MoveWorld()) {
                var result = arm(world);
                world.gaps.add(missing);
                world.body.frame();
                assertEquals("missing column " + missing, 0, world.body.jumps);
                assertTrue(world.body.control.neutral());
                assertTrue(result.isDone());
                assertFalse(result.join().isSuccess());
            }
        }
    }

    @Test public void requiresObservedFlightAndSupportedLandingOnTheFarBank() throws Exception {
        for (String problem : List.of("noFlight", "sameBank", "lostBank")) {
            try (var world = new MoveWorld()) {
                var body = world.body;
                var result = arm(world);
                body.frame();
                assertTrue(body.jumpPulse);
                if (!problem.equals("noFlight")) {
                    body.grounded = false;
                    body.y = 64.42;
                    body.frame();
                    assertFalse(result.isDone());
                }
                if (problem.equals("lostBank")) world.gaps.add(3);
                body.grounded = true;
                body.y = 64;
                body.x = problem.equals("sameBank") ? .75 : 3.5;
                body.frame();
                assertTrue(body.control.neutral());
                assertTrue(result.isDone());
                assertEquals(problem, OFF_ROUTE, result.join().getOutcome());
                assertEquals(1, world.plans.size());
            }
        }
    }

    @Test public void aRouteWithoutAnActionPolicyCannotExecuteEvenAWellFormedJump() throws Exception {
        var path = List.of(new RouteStep(new Vec3d(.5, 64, .5), new Vec3d(3.5, 64, .5), PARKOUR));
        var route = new RouteResult(null, SearchStatus.REACHED, 1, Set.of(), 1., path, path);
        try (var world = new MoveWorld(param -> frame -> QueryStep.ready(route))) {
            var result = world.body.move(3.5).getCompletion().toCompletableFuture();
            MoveMcpControllerTest.drive(world.body, result);
            assertNull(world.plans.get(0).getPolicy());
            assertEquals(UNSUPPORTED_TERRAIN, result.join().getOutcome());
            assertEquals(0, world.body.jumps);
        }
    }

    @Test public void rejectsConstructionAndMalformedJumpsEvenIfReturnedByThePlanner() throws Exception {
        var start = new Vec3d(.5, 64, .5);
        for (var step : List.of(new RouteStep(start, new Vec3d(1.5, 64, .5), BRIDGE),
                new RouteStep(start, new Vec3d(.5, 65, .5), PILLAR),
                new RouteStep(start, new Vec3d(1.5, 64, .5), PARKOUR),
                new RouteStep(start, new Vec3d(4.5, 64, .5), PARKOUR),
                new RouteStep(start, new Vec3d(2.5, 64, 1.5), PARKOUR),
                new RouteStep(start, new Vec3d(3., 64, .5), PARKOUR),
                new RouteStep(start, new Vec3d(2.5, 65, .5), PARKOUR))) {
            var path = List.of(step);
            var route = new RouteResult(null, SearchStatus.REACHED, 1, Set.of(), 1., path, path);
            try (var world = new MoveWorld(param -> frame -> QueryStep.ready(route))) {
                var move = new MoveMcpController(world.body.moves, Runnable::run);
                var to = step.getTo();
                var result = move.moveTo(to.x(), to.y(), to.z(), null, null, null, null, null);
                MoveMcpControllerTest.drive(world.body, result);
                assertEquals(step.toString(), UNSUPPORTED_TERRAIN, result.join().getOutcome());
                assertFalse(result.join().isStarted());
                assertEquals(0, world.body.jumps);
            }
        }
    }

    private static CompletableFuture<WalkResult> exact(MoveWorld world, double x) {
        var move = new MoveMcpController(world.body.moves, Runnable::run);
        return move.moveTo(x, 64., .5, null, null, null, null, null);
    }

    private static CompletableFuture<WalkResult> arm(MoveWorld world) throws Exception {
        world.gaps.addAll(List.of(1, 2));
        var result = exact(world, 3.5);
        var body = world.body;
        while (!result.isDone() && !body.control.sprint() && body.time < 200) {
            body.frame();
            if (body.control.neutral()) Thread.sleep(1);
        }
        assertTrue(body.diagnostics.toString(), body.control.sprint());
        assertFalse(body.jumpPulse);
        return result;
    }

    /** Drive with the actual granted control and jump pulse. Only the physics are simulated. */
    static void cross(MoveWorld world, CompletableFuture<?> result, double target) throws Exception {
        var body = world.body;
        boolean sprint = false, landed = false;
        while (body.time < 500 && !result.isDone()) {
            body.frame();
            assertTrue(body.uses.isEmpty());
            if (body.jumpPulse) {
                assertTrue(sprint);
                assertTrue(body.control.forward() > 0);
                assertEquals(-90, body.yaw, .01);
                body.vx += .2;
                body.vy = .42;
                body.grounded = false;
            }
            sprint = body.control.sprint();
            if (!body.grounded) {
                assertFalse(result.isDone());
                assertTrue(sprint);
                body.vx += body.control.forward() * (body.jumpPulse ? .1274 : .0255);
                body.x += body.vx;
                body.vx *= body.jumpPulse ? .546 : .91;
                body.y += body.vy;
                body.vy = (body.vy - .08) * .98;
                if (body.y <= 64) {
                    assertFalse(world.gaps.contains((int) body.x));
                    body.grounded = landed = true;
                    body.y = 64;
                    body.vy = 0;
                }
            } else {
                body.travel();
                assertFalse(world.gaps.contains((int) body.x));
                if (body.control.neutral()) Thread.sleep(1);
            }
        }
        assertTrue(body.diagnostics.toString(), result.isDone());
        assertTrue(body.diagnostics.toString(), landed);
        assertEquals(1, body.jumps);
        assertEquals(body.diagnostics.toString(), target, body.x, .3);
        assertEquals(.5, body.z, .15);
        int available = world.stock.getOccupiedSlots().stream().mapToInt(slot -> slot.getStack().getCount()).sum();
        for (var plan : world.plans) assertEquals(new RoutePolicy(MAX_GAP, available, 0., 0.), plan.getPolicy());
    }
}
