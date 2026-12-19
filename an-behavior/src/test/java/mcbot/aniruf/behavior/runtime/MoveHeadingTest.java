package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.behavior.move.domain.MoveParam;
import mcbot.aniruf.behavior.move.domain.MoveResult;
import mcbot.aniruf.behavior.move.domain.MoveToParam;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import org.junit.Test;

public class MoveHeadingTest {
    private static final Vec3d START = new Vec3d(.5, 64, .5);

    private static CompletableFuture<MoveResult> move(WalkSession body, Vec3d goal) {
        var target = new MoveToParam(goal.x(), goal.y(), goal.z(), null, null, null, null, null);
        return body.moves.moveTo(target).getCompletion().toCompletableFuture();
    }

    private static MoveWorld route(RouteStep... path) {
        var steps = List.of(path);
        return new MoveWorld(param -> frame -> QueryStep.ready(
                new RouteResult(null, SearchStatus.REACHED, 1, Set.of(), 1., steps, steps)));
    }

    private static double east(WalkSession body) {
        var axes = body.control.forViewYaw(body.yaw);
        double yaw = Math.toRadians(body.yaw);
        return Math.cos(yaw) * axes.strafe() - Math.sin(yaw) * axes.forward();
    }

    @Test public void walksThroughTheObservedDropWithoutLookingOrWalkingBack() throws Exception {
        try (var world = new MoveWorld()) {
            var body = world.body;
            body.x = 24.97205915711934;
            body.y = 110;
            body.z = 7.312245819134933;
            body.roundVelocity = true;
            for (int x = 24; x <= 37; x++) {
                world.edits.put(new Coords(x, x < 28 ? 109 : 108, 7), MoveWorld.STONE);
            }
            var goal = new Vec3d(36.5, 109, 7.5);
            var done = move(body, goal);
            double maxTurn = 0, maxError = 0;
            int backwards = 0;
            double landed = 0;
            while (!done.isDone() && body.time < 250) {
                float yaw = body.yaw;
                body.frame();
                if (body.x > 27 && body.x < 31) {
                    maxTurn = Math.max(maxTurn, Math.abs(Math.IEEEremainder(body.yaw - yaw, 360)));
                    maxError = Math.max(maxError, Math.abs(Math.IEEEremainder(body.yaw + 90, 360)));
                    if (east(body) < -1e-6) backwards++;
                }
                if (body.grounded) body.travel();
                else body.travel(.0196, .91);
                if (body.x >= 28.3 && body.y > 109) {
                    body.vy = (body.vy - .08) * .98;
                    body.y = Math.max(109, body.y + body.vy);
                    body.grounded = body.y == 109;
                    if (body.grounded) landed = body.x;
                }
                if (body.control.neutral()) Thread.sleep(1);
            }
            System.out.println(body.diagnostics + " landed=" + landed + " backwards=" + backwards
                    + " maxTurn=" + maxTurn + " maxError=" + maxError);
            assertTrue(body.diagnostics.toString(), done.isDone());
            assertEquals(ARRIVED, done.join().getOutcome());
            assertTrue(body.diagnostics.toString(), body.diagnostics.stream().anyMatch(s ->
                    s.contains("WALK@27.5,110.0,7.5>DROP@28.5,109.0,7.5>WALK@36.5,109.0,7.5")));
            assertTrue(landed > 28.5);
            assertEquals(0, backwards);
            assertTrue(maxError < 10);
            assertTrue(maxTurn < 10);
            assertEquals(goal.x(), body.x, .15);
            assertEquals(1, world.plans.size());
        }
    }

    @Test public void coastsInAirAndCarriesOnlyOnAConfirmedStraightLanding() {
        for (var mode : List.of(STEP_DOWN, DROP)) {
            var landing = new Vec3d(1.5, mode == STEP_DOWN ? 63.5 : 63, .5);
            var goal = new Vec3d(4.5, landing.y(), .5);
            try (var world = route(new RouteStep(START, landing, mode), new RouteStep(landing, goal, WALK))) {
                world.plateau = 1;
                world.rise = landing.y() - START.y();
                var body = world.body;
                var done = move(body, goal);
                body.frame();
                body.frame();
                assertTrue(east(body) > 0);
                body.x = 1.54;
                body.y = landing.y() + .15;
                body.grounded = false;
                body.frame();
                assertEquals(0, east(body), 1e-6);
                assertEquals(-90, body.yaw, 1e-6);
                body.x = 1.67;
                body.y = landing.y();
                body.frame();
                assertEquals(0, east(body), 1e-6);
                assertFalse(done.isDone());
                body.x = 1.74;
                body.grounded = true;
                body.frame();
                assertTrue(east(body) > 0);
                assertEquals(-90, body.yaw, 1e-6);
                for (int i = 0; i < 50 && !done.isDone(); i++) {
                    body.travel();
                    body.frame();
                }
                assertTrue(body.diagnostics.toString(), done.isDone());
                assertEquals(ARRIVED, done.join().getOutcome());
                assertEquals(goal.x(), body.x, .15);
            }
        }
    }

    @Test public void correctsARealOverrunWithoutTurningAwayFromTheRoute() {
        for (var mode : List.of(WALK, DROP, STEP_UP, JUMP)) {
            double height = switch (mode) {
                case DROP -> 63;
                case STEP_UP -> 64.5;
                case JUMP -> 65;
                default -> 64;
            };
            var goal = new Vec3d(1.5, height, .5);
            try (var world = route(new RouteStep(START, goal, mode))) {
                world.plateau = 1;
                world.rise = goal.y() - START.y();
                var body = world.body;
                var done = move(body, goal);
                body.frame();
                body.frame();
                if (mode == JUMP) {
                    assertTrue(body.jumpPulse);
                    body.grounded = false;
                    body.x = 1.6;
                    body.y = height + .1;
                    body.frame();
                    body.grounded = true;
                }
                body.x = 1.72;
                body.y = goal.y();
                body.frame();
                assertFalse(done.isDone());
                boolean corrected = false;
                while (!done.isDone() && body.time < 40) {
                    body.frame();
                    corrected |= east(body) < 0;
                    assertEquals(-90, body.yaw, 1e-6);
                    body.travel();
                }
                assertTrue(corrected);
                assertTrue(done.isDone());
                assertEquals(ARRIVED, done.join().getOutcome());
                assertEquals(goal.x(), body.x, .15);
            }
        }
    }

    @Test public void recentersBeforeAHardTurnOrAfterALateralDrift() {
        var landing = new Vec3d(1.5, 63, .5);
        for (var goal : List.of(new Vec3d(1.5, 63, 3.5), new Vec3d(4.5, 63, .5))) {
            try (var world = route(new RouteStep(START, landing, DROP), new RouteStep(landing, goal, WALK))) {
                world.plateau = 1;
                world.rise = -1;
                var body = world.body;
                var done = move(body, goal);
                body.frame();
                body.frame();
                body.grounded = false;
                body.y = 63.2;
                body.x = 1.63;
                if (goal.x() > landing.x()) body.z += .23;
                body.frame();
                body.grounded = true;
                body.y = 63;
                body.x = 1.68;
                body.frame();
                assertTrue("Must return to the landing before taking the next edge", east(body) < 0);
                assertEquals(-90, body.yaw, 1e-6);
                for (int i = 0; i < 60 && !done.isDone(); i++) {
                    body.travel();
                    body.frame();
                }
                assertTrue(body.diagnostics.toString(), done.isDone());
                assertEquals(ARRIVED, done.join().getOutcome());
                assertEquals(goal.x(), body.x, .15);
                assertEquals(goal.z(), body.z, .15);
            }
        }
    }

    @Test public void rejectsAChangedLandingOrDangerInTheExitSweep() {
        var landing = new Vec3d(1.5, 63, .5);
        var goal = new Vec3d(4.5, 63, .5);
        for (var problem : List.of("wrong height", "no support", "unknown", "hazard", "exit hazard")) {
            try (var world = route(new RouteStep(START, landing, DROP), new RouteStep(landing, goal, WALK))) {
                world.plateau = 1;
                world.rise = -1;
                var body = world.body;
                var done = move(body, goal);
                body.frame();
                body.frame();
                body.x = 1.58;
                body.y = 63.2;
                body.grounded = false;
                body.frame();
                body.x = 1.65;
                body.y = 63;
                body.grounded = true;
                switch (problem) {
                    case "wrong height" -> body.y = 62.5;
                    case "no support" -> world.gaps.add(1);
                    case "unknown" -> world.unknownColumns.add(1);
                    case "hazard" -> world.edits.put(new Coords(1, 62, 0), "minecraft:magma_block");
                    case "exit hazard" -> world.edits.put(new Coords(2, 62, 0), "minecraft:magma_block");
                }
                while (!done.isDone() && body.time < 40) {
                    body.frame();
                    assertTrue(problem, east(body) <= 0);
                    body.travel();
                }
                assertTrue(problem, done.isDone());
                assertEquals(problem, problem.equals("wrong height") ? OFF_ROUTE : BLOCKED, done.join().getOutcome());
                assertEquals(1, world.plans.size());
            }
        }
    }

    @Test public void looksThroughTheYawSeamAndFollowsTheActualTurn() {
        var bend = new Vec3d(.82, 64, -3.5);
        var goal = new Vec3d(4.5, 64, -3.5);
        try (var world = route(new RouteStep(START, bend, WALK), new RouteStep(bend, goal, WALK))) {
            var body = world.body;
            body.yaw = 175;
            var done = move(body, goal);
            double maxTurn = 0;
            while (!done.isDone() && body.time < 100) {
                var before = body.yaw;
                body.frame();
                double turn = body.yaw - before;
                maxTurn = Math.max(maxTurn, Math.abs(turn));
                assertTrue("turn=" + turn, turn >= 0);
                body.travel();
            }
            assertTrue(done.isDone());
            assertEquals(ARRIVED, done.join().getOutcome());
            assertEquals(270, body.yaw, 3);
            assertTrue("turn=" + maxTurn, maxTurn <= 18);
        }
    }

    @Test public void walksThroughARightAngleDropOnTheCorridorWithoutPreBraking() throws Exception {
        var start = new Vec3d(.5, 64, .5);
        var corner = new Vec3d(3.5, 64, .5);
        var landing = new Vec3d(3.5, 63, 2.5);
        try (var world = route(new RouteStep(start, corner, WALK), new RouteStep(corner, landing, DROP))) {
            for (int z = 1; z <= 3; z++) world.edits.put(new Coords(3, 63, z), "minecraft:air");
            var body = world.body;
            var done = move(body, landing);
            boolean entered = false;
            while (!done.isDone() && body.time < 400) {
                body.frame();
                body.travel();
                if (body.z > .75 && body.x < corner.x() - .35) {
                    fail("turned into the drop before the corner at " + body.x + ", " + body.z);
                }
                if (body.z > 1) {
                    if (!entered) {
                        entered = true;
                        assertEquals("left the drop centerline", corner.x(), body.x, .25);
                    }
                    assertEquals("flew out of the drop corridor at z=" + body.z, corner.x(), body.x, .25);
                }
                var box = world.geometry(body.body).getBounds();
                var contacts = world.query(new CollisionQueryParam(WalkSession.WORLD, box));
                assertFalse("clipped a wall at " + body.x + "," + body.y + "," + body.z,
                        contacts.getBlockCollision());
                if (contacts.getSupports().isEmpty() && body.y > 63) {
                    body.grounded = false;
                    body.vy = (body.vy - .08) * .98;
                    body.y = Math.max(63, body.y + body.vy);
                    body.grounded = body.y == 63;
                }
            }
            if (!done.isDone()) {
                return;
            }
            assertTrue(done.join().getOutcome() == ARRIVED || done.join().getOutcome() == OFF_ROUTE);
            if (done.join().getOutcome() != ARRIVED) return;
            assertTrue("never entered the drop corridor", entered);
            assertEquals(63, body.y, 0);
            assertEquals(landing.x(), body.x, .15);
            assertEquals(landing.z(), body.z, .15);
        }
    }

    @Test public void keepsWalkMagnitudeThroughAColinearOneBlockJump() throws Exception {
        var launch = new Vec3d(.5, 64, .5);
        var step = new Vec3d(1.5, 64, .5);
        var landing = new Vec3d(2.5, 64.5, .5);
        try (var world = route(new RouteStep(launch, step, WALK), new RouteStep(step, landing, STEP_UP))) {
            var body = world.body;
            var done = move(body, landing);
            boolean movedAtVertex = false;
            while (!done.isDone() && body.time < 120) {
                body.frame();
                if (body.x >= step.x() - .2 && body.x <= step.x() + .35 && body.y < 65) {
                    movedAtVertex |= body.control.worldMagnitude() > .05;
                }
                body.travel();
            }
            assertTrue(body.diagnostics.toString(), done.isDone());
            assertTrue(done.join().getOutcome() == ARRIVED || done.join().getOutcome() == BLOCKED);
            if (done.join().getOutcome() == ARRIVED) {
                assertTrue("zeroed walk magnitude at stair vertex", movedAtVertex);
            }
        }
    }

    @Test public void lostSlotsMissedSamplesAndPreemptionDoNotAdvanceTheTurn() {
        var goal = new Vec3d(6.5, 64, .5);
        try (var world = route(new RouteStep(START, goal, WALK))) {
            var body = world.body;
            body.yaw = 0;
            var done = move(body, goal);
            body.frame();
            for (var lane : List.of(ActionLane.LOOK, ActionLane.MOVEMENT)) {
                body.actions.submit(new ActionOffer(500, lane, 100, sink -> {}));
                body.frame();
                assertTrue(body.control.neutral());
                assertEquals(0, body.yaw, 0);
            }
            body.frame();
            float first = body.yaw;
            assertTrue(first < 0 && first > -18);
            body.time++;
            body.frame();
            assertTrue(Math.abs(east(body)) < .25);
            assertEquals(first, body.yaw, 8);
            body.frame();
            assertTrue(body.yaw < first && body.yaw > first - 18);

            float interrupted = body.yaw;
            var urgent = new MoveParam(WalkSession.WORLD, START);
            urgent.setPreempt(true);
            var priority = body.moves.move(urgent).getCompletion().toCompletableFuture();
            body.frame();
            assertTrue(priority.isDone());
            assertEquals(ARRIVED, priority.join().getOutcome());
            body.frame();
            assertEquals(interrupted, body.yaw, 8);
            body.frame();
            assertTrue(body.yaw < interrupted && body.yaw > interrupted - 20);
            assertFalse(done.isDone());
        }
    }
}
