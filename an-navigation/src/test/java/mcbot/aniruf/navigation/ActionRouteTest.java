package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.enums.SearchStatus.*;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static org.junit.Assert.*;

import java.util.List;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.exception.NavigationException;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteRejection;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.route.enums.RouteRejectionStage;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import mcbot.aniruf.navigation.traversal.enums.Movement;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;
import org.junit.Test;

/** Exercise the session queue, snapshot sampler, worker and returned execution sequence together. */
public class ActionRouteTest {
    private static final int RADIUS = 10;
    private static final NavigationBounds BOUNDS = new NavigationBounds(RADIUS, 3, 0, 4096);
    private static final Vec3d END = new Vec3d(5.5, 64, .5);

    @Test public void crossesFourByBuildingTwoThenJumpingWithARealLanding() throws Exception {
        try (var world = new TestTerrain()) {
            gap(world, 1, 4, RADIUS);
            var query = new RouteQuery(world.sampler);
            assertEquals(UNREACHABLE, world.await(world.queue.submit(query, new RouteParam(BOUNDS, END))).getStatus());
            assertEquals(UNREACHABLE, route(world, END, policy(1)).getStatus());
            var result = route(world, END, policy(2));
            assertRoute(result, BRIDGE, BRIDGE, PARKOUR);
            var path = result.getSimplified();
            assertEquals(new Vec3d(1.5, 64, .5), path.get(0).getTo());
            assertEquals(new Vec3d(2.5, 64, .5), path.get(1).getTo());
            assertEquals(END, path.get(2).getTo());
            assertEquals(5 + 2 * 16 + 12 + 3 * 4.65, result.getCost(), 1.e-8);
            var full = route(world, END, new RoutePolicy(2, 4, 0., 12.));
            assertRoute(full, BRIDGE, BRIDGE, BRIDGE, BRIDGE, WALK);
            assertEquals(5 + 4 * 16 + 4.65, full.getCost(), 1.e-8);
        }
    }

    @Test public void publicWalkingLegUsesEvenALongerNaturalDetourBeforeConstructing() throws Exception {
        try (var world = new TestTerrain()) {
            gap(world, 1, 4, 6);
            var query = new RouteQuery(world.sampler);
            var walk = RouteQuery.walkingLeg(new RouteParam(BOUNDS, END, policy(4)), world.body, .15);
            var result = world.await(world.queue.submit(query, walk));
            assertEquals(REACHED, result.getStatus());
            assertTrue(result.getSteps().stream().allMatch(s -> s.getMovement() == WALK));
            assertTrue(result.getSteps().stream().anyMatch(s -> Math.abs(s.getTo().z() - .5) >= 7));
            gap(world, 1, 4, RADIUS);
            var bridge = world.await(world.queue.submit(query, walk));
            assertRoute(bridge, BRIDGE, BRIDGE, PARKOUR);
            assertEquals(END, bridge.getSelectedTarget());
        }
    }

    @Test public void pillarEndsOneBelowLedgeAndDoesNotSharePhantomSupport() throws Exception {
        try (var world = new TestTerrain()) {
            ledge(world, 1);
            var goal = new Vec3d(1.5, 66, .5);
            assertEquals(UNREACHABLE, route(world, goal, policy(0)).getStatus());
            var result = route(world, goal, policy(2));
            assertRoute(result, PILLAR, JUMP);
            assertEquals(new Vec3d(.5, 65, .5), result.getSteps().get(0).getTo());
            assertEquals(16 + 4.65 + 10, result.getCost(), 1.e-8);
            for (int z = -RADIUS; z <= RADIUS; z++) world.block(0, 67, z, 1);
            assertEquals(UNREACHABLE, route(world, goal, policy(2)).getStatus());
        }
    }

    @Test public void countsBothConstructionPrefixesOverTheEntirePath() throws Exception {
        try (var world = new TestTerrain()) {
            gap(world, 1, 4, RADIUS);
            ledge(world, 9);
            var goal = new Vec3d(9.5, 66, .5);
            assertEquals(UNREACHABLE, route(world, goal, policy(2)).getStatus());
            var result = route(world, goal, policy(3));
            assertRoute(result, BRIDGE, BRIDGE, PARKOUR, WALK, PILLAR, JUMP);
            assertEquals(goal, result.getSimplified().get(5).getTo());
            assertEquals(new Vec3d(8.5, 65, .5), result.getSimplified().get(5).getFrom());
        }
    }

    @Test public void preservesAnExpensiveDryApproachWhenTheCheaperOneWouldExhaustStock() throws Exception {
        try (var world = new TestTerrain()) {
            gap(world, 1, 4, 5);
            var detour = route(world, END, new RoutePolicy(2, 2, 100., 0.));
            assertEquals(REACHED, detour.getStatus());
            assertTrue(detour.getSteps().stream().allMatch(s -> s.getMovement() == WALK));
            assertRoute(route(world, END, policy(2)), BRIDGE, BRIDGE, PARKOUR);
            ledge(world, 9);
            var goal = new Vec3d(9.5, 66, .5);
            // Jump is disabled. A full bridge to x=5 is cheaper than going around, but
            // remaining stock cannot cover both it and the mandatory final pillar.
            var result = route(world, goal, new RoutePolicy(0, 4, 0., 0.));
            assertEquals(REACHED, result.getStatus());
            assertTrue(result.getSteps().stream().noneMatch(s -> s.getMovement() == BRIDGE));
            assertTrue(result.getSteps().stream().anyMatch(s -> s.getMovement() == PILLAR));
        }
    }

    @Test public void nonAirLiquidsUnknownCellsAndLowCeilingsDoNotBecomeLaunchSites() throws Exception {
        try (var world = new TestTerrain()) {
            gap(world, 1, 4, RADIUS);
            for (String type : List.of("minecraft:water", "minecraft:lava", "minecraft:torch")) {
                for (int z = -RADIUS; z <= RADIUS; z++) world.types.put(new Coords(1, 63, z), type);
                assertEquals(UNREACHABLE, route(world, END, policy(4)).getStatus());
            }
            gap(world, 1, 4, RADIUS);
            for (int z = -RADIUS; z <= RADIUS; z++) world.unloaded.add(new Coords(1, 63, z));
            var missing = route(world, END, policy(4));
            assertEquals(INSUFFICIENT_DATA, missing.getStatus());
            assertEquals(new RouteRejection(RouteRejectionStage.START, Obstruction.UNKNOWN), missing.getRejection());
            world.unloaded.clear();
            for (int z = -RADIUS; z <= RADIUS; z++) world.block(3, 66, z, 1);
            assertEquals(UNREACHABLE, route(world, END, policy(2)).getStatus());
            assertRoute(route(world, END, policy(4)), BRIDGE, BRIDGE, BRIDGE, BRIDGE, WALK);
        }
    }

    @Test public void requiresRunwayAndRespectsOptInExpansionAndJumpLimits() throws Exception {
        try (var world = new TestTerrain()) {
            gap(world, 1, 2, RADIUS);
            var goal = new Vec3d(3.5, 64, .5);
            assertRoute(route(world, goal, policy(0)), PARKOUR);
            assertEquals(UNREACHABLE, route(world, goal, new RoutePolicy(1, 0, 0., 0.)).getStatus());
            var limited = new RouteParam(new NavigationBounds(5, 0, 0, 1), goal, policy(0));
            var query = new RouteQuery(world.sampler);
            assertEquals(BUDGET_EXHAUSTED, world.await(world.queue.submit(query, limited)).getStatus());
            for (var invalid : List.of(policy(-1), policy(65), new RoutePolicy(3, 0, 0., 0.),
                    new RoutePolicy(1, 0, null, 0.), new RoutePolicy(1, 0, 0., Double.NaN))) {
                assertThrows(NavigationException.class, () -> query.prepare(new RouteParam(BOUNDS, goal, invalid)));
            }
            gap(world, 4, 4, RADIUS);
            assertEquals(UNREACHABLE, route(world, goal, policy(0)).getStatus());
        }
    }

    @Test public void westboundCoordinatesAndTakeoffFaceAreCheckedBeforeBuilding() throws Exception {
        try (var world = new TestTerrain()) {
            gap(world, -4, -1, RADIUS);
            var target = new Vec3d(-4.5, 64, .5);
            var result = route(world, target, policy(2));
            assertRoute(result, BRIDGE, BRIDGE, PARKOUR);
            assertEquals(new Vec3d(-.5, 64, .5), result.getSteps().get(0).getTo());
            assertEquals(new Vec3d(-1.5, 64, .5), result.getSteps().get(1).getTo());
            // Still standable, but no full block face against which to place the first support.
            for (int z = -RADIUS; z <= RADIUS; z++) {
                world.blocks.put(new Coords(0, 63, z), List.of(new Box3d(.25, 63, z, .75, 64, z + 1)));
            }
            assertEquals(UNREACHABLE, route(world, target, policy(4)).getStatus());
        }
    }

    @Test public void preservesFractionalGoalsWithoutInventingSupportOrForcingConstruction() throws Exception {
        try (var world = new TestTerrain()) {
            var goal = new Vec3d(-2.2, 64, -.75);
            var result = route(world, goal, policy(64));
            assertEquals(REACHED, result.getStatus());
            var path = result.getSimplified();
            assertFalse(path.isEmpty());
            assertTrue(path.stream().allMatch(s -> s.getMovement() == WALK));
            assertEquals(goal, path.get(path.size() - 1).getTo());
            var invalid = route(world, new Vec3d(11.5, 64, .5), policy(64));
            assertEquals(INSUFFICIENT_DATA, invalid.getStatus());
            assertEquals(Obstruction.OUT_OF_RANGE, invalid.getRejection().getObstruction());
            assertTrue(invalid.getBlocked().isEmpty());
            assertTrue(invalid.getSteps().isEmpty());
        }
    }

    private static RoutePolicy policy(int blocks) {
        return new RoutePolicy(2, blocks, 0., 0.);
    }

    private static RouteResult route(TestTerrain world, Vec3d goal, RoutePolicy policy) throws Exception {
        return world.await(world.queue.submit(new RouteQuery(world.sampler), new RouteParam(BOUNDS, goal, policy)));
    }

    private static void gap(TestTerrain world, int left, int right, int width) {
        for (int x = left; x <= right; x++) {
            for (int z = -width; z <= width; z++) {
                world.block(x, 63, z, 0);
                world.types.put(new Coords(x, 63, z), "air");
            }
        }
    }

    private static void ledge(TestTerrain world, int start) {
        for (int x = start; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                world.block(x, 64, z, 1);
                world.block(x, 65, z, 1);
            }
        }
    }

    private static void assertRoute(RouteResult result, Movement... moves) {
        assertEquals(REACHED, result.getStatus());
        assertEquals(List.of(moves), result.getSimplified().stream().map(RouteStep::getMovement).toList());
        Vec3d position = result.getSampling().getStart();
        for (var step : result.getSimplified()) {
            assertEquals(position, step.getFrom());
            position = step.getTo();
        }
    }
}
