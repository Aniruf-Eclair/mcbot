package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.enums.SearchStatus.*;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static org.junit.Assert.*;

import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.route.domain.RouteAnchor;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteSelectionParam;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import org.junit.Test;

/**
 * Uphill walking legs must approach by gaining height. A covered pit that is closer in
 * 3D (and in raw horizontal-plus-climb) still loses. Exact cells and anchor selection
 * without a trip goal keep their own scores.
 */
public class NavElevationRouteTest {
    private static final NavigationBounds BOUNDS = new NavigationBounds(16, 3, 3, 8192);
    private static final RoutePolicy NO_BUILD = new RoutePolicy(0, 0, 0., 0.);
    private static final Vec3d GOAL = new Vec3d(6.5, 113, 6.5);
    private static final double START_FEET_Y = 103;
    private static final Vec3d START = new Vec3d(0, START_FEET_Y, 0);
    /** Standable cave under the floor, nearer the goal in 3D than the start or the side step. */
    private static final Vec3d CAVE = new Vec3d(5.5, 100, 5.5);
    /** Gains height, but away from the goal, so 3D and raw climb-remaining both prefer the cave. */
    private static final Vec3d STEP = new Vec3d(.5, START_FEET_Y + .5, -1.5);

    private static void platform(TestTerrain world) {
        for (int x = -2; x <= 8; x++) {
            for (int z = -2; z <= 8; z++) world.block(x, 102, z, 1);
        }
    }

    /** Floor removed, cave floor at feet 100, stone ceiling flush with the surrounding floor. */
    private static void coveredPit(TestTerrain world) {
        for (int x = 4; x <= 6; x++) {
            for (int z = 4; z <= 6; z++) {
                world.block(x, 102, z, 1);
                world.block(x, 101, z, 0);
                world.block(x, 100, z, 0);
                world.block(x, 99, z, 1);
            }
        }
    }

    /** One open slab that gains height, off to the side of the goal. */
    private static void step(TestTerrain world) {
        world.block(0, 103, -2, .5);
    }

    private static void highBody(TestTerrain world) {
        world.body = new Box3d(-0.3, START_FEET_Y, -0.3, 0.3, START_FEET_Y + 1.8, 0.3);
    }

    private RouteResult walkLeg(TestTerrain world, Vec3d goal, double minimumProgress) throws Exception {
        var param = new RouteParam(BOUNDS, goal, NO_BUILD);
        var request = RouteQuery.walkingLeg(param, world.body, minimumProgress);
        return world.await(world.queue.submit(new RouteQuery(world.sampler), request));
    }

    @Test public void highGoalPrefersStepOverCoveredPit() throws Exception {
        assertTrue(CAVE.distanceTo(GOAL) < START.distanceTo(GOAL));
        assertTrue(CAVE.distanceTo(GOAL) < STEP.distanceTo(GOAL));
        double caveApproach = Math.hypot(GOAL.x() - CAVE.x(), GOAL.z() - CAVE.z()) + (GOAL.y() - CAVE.y());
        double stepApproach = Math.hypot(GOAL.x() - STEP.x(), GOAL.z() - STEP.z()) + (GOAL.y() - STEP.y());
        assertTrue(caveApproach < stepApproach);
        try (var world = new TestTerrain()) {
            highBody(world);
            platform(world);
            coveredPit(world);
            step(world);
            var result = walkLeg(world, GOAL, .15);
            assertEquals(REACHED, result.getStatus());
            assertNotNull(result.getSelectedTarget());
            assertTrue(result.getSelectedTarget().y() > START_FEET_Y + .4);
            for (var move : result.getSteps()) {
                assertTrue(move.getTo().y() + 1.e-3 >= START_FEET_Y);
                assertTrue(move.getMovement() != DROP);
            }
            assertTrue(result.getSteps().stream().anyMatch(s -> s.getMovement() == STEP_UP));
        }
    }

    @Test public void highGoalDeadEndDoesNotDropIntoHoleWithoutRampOrBuild() throws Exception {
        try (var world = new TestTerrain()) {
            highBody(world);
            platform(world);
            coveredPit(world);
            var result = walkLeg(world, GOAL, .15);
            assertEquals(UNREACHABLE, result.getStatus());
            assertNull(result.getSelectedTarget());
        }
    }

    @Test public void walkingLegBuildsRelayWhenGoalIsHighButXzInsideSample() {
        var body = new Box3d(-0.3, START_FEET_Y, -0.3, 0.3, START_FEET_Y + 1.8, 0.3);
        var param = new RouteParam(BOUNDS, GOAL, NO_BUILD);
        var relay = RouteQuery.walkingLeg(param, body, .15);
        assertNull(relay.getTarget());
        assertNotNull(relay.getSelection());
        assertNotNull(relay.getSelection().getAnchor());
        assertTrue(relay.getSelection().getAnchor().getAnchor().y() > START_FEET_Y);
    }

    @Test public void exactStepInsideVerticalWindowIgnoresACloserPit() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(1, 64, 0, .5);
            world.block(2, 64, 0, .5);
            for (int z = 1; z <= 2; z++) {
                world.block(1, 63, z, 0);
                world.types.put(new Coords(1, 63, z), "air");
                world.block(1, 61, z, 1);
            }
            var goal = new Vec3d(2.5, 64.5, .5);
            var bounds = new NavigationBounds(8, 3, 3, 8192);
            var param = new RouteParam(bounds, goal, NO_BUILD);
            var leg = RouteQuery.walkingLeg(param, world.body, .15);
            assertEquals(goal, leg.getTarget());
            var result = world.await(world.queue.submit(new RouteQuery(world.sampler), leg));
            assertEquals(REACHED, result.getStatus());
            assertEquals(goal, result.getSelectedTarget());
            assertTrue(result.getSteps().stream().noneMatch(s -> s.getTo().y() < 64 - 1.e-6));
        }
    }

    @Test public void exactDropInsideVerticalWindowStillReachesALowerCell() throws Exception {
        try (var world = new TestTerrain()) {
            for (int x = 1; x <= 2; x++) {
                world.block(x, 63, 0, 0);
                world.types.put(new Coords(x, 63, 0), "air");
                world.block(x, 61, 0, 1);
            }
            var goal = new Vec3d(2.5, 62, .5);
            var bounds = new NavigationBounds(8, 3, 3, 8192);
            var param = new RouteParam(bounds, goal, NO_BUILD);
            var leg = RouteQuery.walkingLeg(param, world.body, .15);
            assertEquals(goal, leg.getTarget());
            var result = world.await(world.queue.submit(new RouteQuery(world.sampler), leg));
            assertEquals(REACHED, result.getStatus());
            assertEquals(goal, result.getSelectedTarget());
            assertTrue(result.getSteps().stream().anyMatch(s -> s.getMovement() == DROP));
        }
    }

    @Test public void landingSelectionWithoutApproachIsNotForcedUphill() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(2, 64, 1, .5);
            var anchor = new Vec3d(2.5, 64, .5);
            var selection = new RouteSelectionParam(3., 0., 20.);
            selection.setAnchor(new RouteAnchor(anchor, 1.5, 2., 0.));
            var request = new RouteParam(new NavigationBounds(3, 2, 2, 128), null);
            request.setSelection(selection);
            var result = world.await(world.queue.submit(new RouteQuery(world.sampler), request));
            assertEquals(REACHED, result.getStatus());
            assertEquals(64, result.getSelectedTarget().y(), 1.e-6);
        }
    }
}
