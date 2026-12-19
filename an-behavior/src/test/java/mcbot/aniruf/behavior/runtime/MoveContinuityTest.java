package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.ARRIVED;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.BLOCKED;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.OFF_ROUTE;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.PARTIAL;
import static mcbot.aniruf.behavior.move.enums.WalkDirection.FORWARD;
import static mcbot.aniruf.navigation.traversal.enums.Movement.WALK;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Set;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.behavior.move.domain.MoveToParam;
import mcbot.aniruf.behavior.move.enums.MoveStage;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import org.junit.Test;

public class MoveContinuityTest {
    private static final Vec3d START = new Vec3d(.5, 64, .5);
    private static final Vec3d CORNER = new Vec3d(2.5, 64, .5);
    private static final Vec3d GOAL = new Vec3d(2.5, 64, 3.5);

    @Test public void carriesMovementThroughAClearLevelCorner() {
        try (var world = corner(START, CORNER, GOAL)) {
            assertEquals(0, driveCorner(world, CORNER, GOAL));
            assertTrue("P3's same corner took 33 ticks", world.body.time < 33);
        }
    }

    @Test public void takesThePreciseRoutePastAnInsideWall() {
        try (var world = corner(START, CORNER, GOAL)) {
            world.edits.put(new Coords(1, 64, 1), MoveWorld.STONE);
            driveCorner(world, CORNER, GOAL);
        }
    }

    @Test public void takesThePreciseRouteWhenTheInsideOfTheBendLacksSupport() {
        var start = new Vec3d(.5, 64, .8);
        var corner = new Vec3d(2.2, 64, .8);
        var goal = new Vec3d(2.2, 64, 3.5);
        try (var world = corner(start, corner, goal)) {
            world.body.z = start.z();
            world.edits.put(new Coords(1, 63, 1), "minecraft:air");
            driveCorner(world, corner, goal);
        }
    }

    @Test public void stopsAtAnExactPointNearAWall() throws Exception {
        try (var world = new MoveWorld()) {
            var point = new Vec3d(2.69, 64, .5);
            world.edits.put(new Coords(3, 64, 0), MoveWorld.STONE);
            world.edits.put(new Coords(3, 65, 0), MoveWorld.STONE);
            var completion = world.body.moves.moveTo(exact(point)).getCompletion().toCompletableFuture();
            MoveMcpControllerTest.drive(world.body, completion);
            assertTrue(completion.join().getOutcome() == ARRIVED || completion.join().getOutcome() == BLOCKED);
            assertEquals(point.x(), world.body.x, .25);
            assertTrue(world.body.x + .3 < 3);
        }
    }

    @Test public void approachesAnExactHighCornerWithoutAcceptingEdgeContact() throws Exception {
        try (var world = banks()) {
            var body = world.body;
            var result = body.moves.moveTo(exact(new Vec3d(28, 110, 7))).getCompletion().toCompletableFuture();
            MoveMcpControllerTest.drive(body, result);
            assertEquals(result.join().toString(), PARTIAL, result.join().getOutcome());
            assertEquals(MoveStage.GOAL, result.join().getStage());
            assertEquals("UNSUPPORTED", result.join().getStopReason());
            assertTrue(result.join().isStarted());
            assertTrue(body.x < 28 && body.z >= 7);
            assertTrue(result.join().getRemainingDistance() < 1);
        }
    }

    @Test public void descendsOntoTheLowerBankAndContinuesToTheExactTarget() throws Exception {
        var floating = new Vec3d(45.2, 110, 6.9);
        for (var target : List.of(new Vec3d(28.5, 109, 6.5), new Vec3d(45.2, 109, 6.9), floating)) {
            try (var world = banks()) {
                var body = world.body;
                var done = body.moves.moveTo(exact(target)).getCompletion().toCompletableFuture();
                while (!done.isDone() && body.time < 500) {
                    body.frame();
                    body.travel();
                    if (body.control.neutral()) Thread.sleep(1);
                    assertTrue(body.uses.isEmpty());
                    assertEquals(0, body.jumps);
                    var box = world.geometry(body.body).getBounds();
                    var contacts = world.query(new CollisionQueryParam(WalkSession.WORLD, box));
                    assertFalse(contacts.getBlockCollision());
                    if (contacts.getSupports().isEmpty()) {
                        // WalkSession supplies horizontal physics. Drop only after the whole body clears the lip.
                        body.vy = (body.vy - .08) * .98;
                        body.y = Math.max(109, body.y + body.vy);
                        body.grounded = body.y == 109;
                    }
                }
                assertTrue(body.diagnostics.toString(), done.isDone());
                assertTrue(body.diagnostics.toString(), body.diagnostics.stream().anyMatch(s -> s.contains("DROP@")));
                assertEquals(109, body.y, 0);
                assertEquals(target.equals(floating) ? 3 : target.x() > 40 ? 2 : 1, world.plans.size());
                assertEquals(target, world.plans.get(world.plans.size() - 1).getTarget());
                assertNull(done.join().getSelectedTarget());
                if (target.equals(floating)) {
                    assertTrue(body.x > 44 && body.x < 46);
                    assertEquals(PARTIAL, done.join().getOutcome());
                    assertEquals(floating, done.join().getOriginalTarget());
                    assertEquals("UNSUPPORTED", done.join().getStopReason());
                    assertEquals(MoveStage.GOAL, done.join().getStage());
                } else {
                    assertEquals(body.diagnostics.toString(), ARRIVED, done.join().getOutcome());
                    assertEquals(target.x(), body.x, .15);
                    assertEquals(target.z(), body.z, .15);
                }
            }
        }
    }

    @Test public void emptyOrBackwardRelayCannotCompleteTheTrip() throws Exception {
        for (var landing : List.of(START, new Vec3d(-1.5, 64, .5))) {
            List<RouteStep> path = landing.equals(START) ? List.of() : List.of(new RouteStep(START, landing, WALK));
            try (var world = new MoveWorld(request -> frame -> QueryStep.ready(
                    new RouteResult(null, SearchStatus.REACHED, 1, Set.of(), 0., path, path, landing, null)))) {
                var result = world.body.moves.moveTo(exact(new Vec3d(30, 64, .5))).getCompletion().toCompletableFuture();
                MoveMcpControllerTest.drive(world.body, result);
                assertEquals(OFF_ROUTE, result.join().getOutcome());
                assertFalse(result.join().isStarted());
                assertEquals(1, world.plans.size());
            }
        }
    }

    private static MoveWorld banks() {
        var world = new MoveWorld();
        var body = world.body;
        body.x = 22.768;
        body.y = 110;
        body.z = 6.602;
        for (int x = 21; x <= 46; x++) {
            world.edits.put(new Coords(x, x < 27 ? 109 : 108, 6), MoveWorld.STONE);
            world.edits.put(new Coords(x, x < 28 ? 109 : 108, 7), MoveWorld.STONE);
        }
        return world;
    }

    @Test public void holdsTheSmallestDirectedExplorationRadius() throws Exception {
        try (var world = new MoveWorld()) {
            var request = new MoveToParam(null, null, null, true, 1., FORWARD, null, null);
            var completion = world.body.moves.moveTo(request).getCompletion().toCompletableFuture();
            MoveMcpControllerTest.drive(world.body, completion);
            var result = completion.join();
            assertTrue(result.getOutcome() == ARRIVED || result.getOutcome() == BLOCKED);
            if (result.getOutcome() == ARRIVED) {
                assertEquals(new Vec3d(1.5, 64, .5), result.getSelectedTarget());
            }
            assertTrue(result.getActualDisplacement() <= 1.05);
        }
    }

    private static int driveCorner(MoveWorld world, Vec3d corner, Vec3d goal) {
        var body = world.body;
        var completion = body.moves.moveTo(exact(goal)).getCompletion().toCompletableFuture();
        int cornerStops = 0, slowFrames = 0;
        while (!completion.isDone() && body.time < 100) {
            body.frame();
            double x = body.x, z = body.z;
            var axes = body.control.forViewYaw(body.yaw);
            body.travel();
            if (x > corner.x() - .45 && z < corner.z() + .3) {
                if (Math.hypot(axes.forward(), axes.strafe()) == 0) cornerStops++;
                if (Math.hypot(body.x - x, body.z - z) < .06) slowFrames++;
            }
            var box = world.geometry(body.body).getBounds();
            var contacts = world.query(new CollisionQueryParam(WalkSession.WORLD, box));
            assertFalse("Body intersected the wall at " + body.x + ", " + body.z, contacts.getBlockCollision());
            assertTrue("Foot center left the floor at " + body.x + ", " + body.z, contacts.getSupports().stream()
                    .anyMatch(s -> s.minX() <= body.x && s.maxX() >= body.x && s.minZ() <= body.z && s.maxZ() >= body.z));
        }
        assertTrue(body.diagnostics.toString(), completion.isDone());
        assertEquals(completion.join().toString(), ARRIVED, completion.join().getOutcome());
        System.out.println("corner elapsed=" + body.time + " neutral=" + cornerStops + " slow=" + slowFrames);
        return cornerStops;
    }

    private static MoveWorld corner(Vec3d start, Vec3d corner, Vec3d goal) {
        return new MoveWorld(param -> frame -> QueryStep.ready(route(
                new RouteStep(start, corner, WALK), new RouteStep(corner, goal, WALK))));
    }

    private static RouteResult route(RouteStep... steps) {
        var path = List.of(steps);
        return new RouteResult(null, SearchStatus.REACHED, 0, Set.of(), 5., path, path);
    }

    private static MoveToParam exact(Vec3d point) {
        return new MoveToParam(point.x(), point.y(), point.z(), null, null, null, null, null);
    }
}
