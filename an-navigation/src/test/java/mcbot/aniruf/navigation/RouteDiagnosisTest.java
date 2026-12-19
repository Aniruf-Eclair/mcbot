package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.TestTerrain.BOUNDS;
import static mcbot.aniruf.navigation.enums.SearchStatus.*;
import static mcbot.aniruf.navigation.route.enums.RouteRejectionStage.*;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.*;
import static org.junit.Assert.*;

import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteRejection;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import org.junit.Test;

public class RouteDiagnosisTest {
    private static final Vec3d TARGET = new Vec3d(2.375, 64, .5);

    @Test public void diagnosesTheExactEndpointBeforeExpandingEitherRouteModel() throws Exception {
        for (var policy : new RoutePolicy[]{null, new RoutePolicy(0, 0, 0., 0.)}) {
            try (var world = new TestTerrain()) {
                var request = new RouteParam(BOUNDS, TARGET, policy);
                world.block(2, 64, 0, 1);
                var badGoal = route(world, request);
                assertRejected(badGoal, new RouteRejection(GOAL, BLOCK_CLEARANCE));
                assertEquals(UNREACHABLE, badGoal.getStatus());
                assertEquals(0, badGoal.getExpanded().intValue());
                assertTrue(badGoal.getBlocked().isEmpty());

                world.block(0, 65, 0, 1);
                var badStart = route(world, request);
                assertRejected(badStart, new RouteRejection(START, BLOCK_CLEARANCE));
                assertEquals(UNREACHABLE, badStart.getStatus());
                assertEquals(0, badStart.getExpanded().intValue());
                assertTrue(badStart.getBlocked().isEmpty());
            }
        }
    }

    @Test public void distinguishesMissingDataNoSupportAndBothBudgets() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(2, 63, 0, 0);
            var unsupported = route(world, new RouteParam(BOUNDS, TARGET));
            assertEquals(UNREACHABLE, unsupported.getStatus());
            assertRejected(unsupported, new RouteRejection(GOAL, UNSUPPORTED));
            world.unloaded.add(new Coords(2, 64, 0));
            var unknown = route(world, new RouteParam(BOUNDS, TARGET));
            assertEquals(INSUFFICIENT_DATA, unknown.getStatus());
            assertRejected(unknown, new RouteRejection(GOAL, UNKNOWN));
            world.unloaded.clear();
            world.block(2, 63, 0, 1);

            var search = route(world, new RouteParam(new NavigationBounds(3, 2, 2, 1), TARGET));
            assertEquals(BUDGET_EXHAUSTED, search.getStatus());
            assertRejected(search, new RouteRejection(SEARCH, null));
            assertEquals(1, search.getExpanded().intValue());

            int before = world.cells;
            var sampling = route(world, new RouteParam(new NavigationBounds(16, 12, 2, 128), TARGET));
            assertEquals(BUDGET_EXHAUSTED, sampling.getStatus());
            assertRejected(sampling, new RouteRejection(SAMPLING, null));
            assertEquals(0, sampling.getExpanded().intValue());
            assertEquals(0, sampling.getSampling().getCells().intValue());
            assertEquals(before, world.cells);
        }
    }

    @Test public void safeFractionalFeetBetweenThreeWallsAreNotRejectedByColumnNeighbours() throws Exception {
        try (var world = new TestTerrain()) {
            var from = new Vec3d(30.5824884101, 109, 10.699999988);
            var to = new Vec3d(29.61238932, 109, 12.44897333);
            world.body = new Box3d(from.x() - .3, from.y(), from.z() - .3,
                    from.x() + .3, from.y() + 1.8, from.z() + .3);
            for (int z = 6; z <= 14; z++) {
                for (int x = 26; x <= 34; x++) world.block(x, 108, z, 1);
            }
            world.block(30, 109, 12, 1);
            world.block(28, 109, 12, 1);
            world.block(29, 109, 13, 1);

            var route = route(world, new RouteParam(BOUNDS, to));
            assertEquals(REACHED, route.getStatus());
            assertNull(route.getRejection());
            assertEquals(to, route.getSelectedTarget());
            assertEquals(to, route.getSimplified().get(route.getSimplified().size() - 1).getTo());
            assertTrue(route.getBlocked().contains(BLOCK_CLEARANCE));
        }
    }

    @Test public void separatesAStandableButSealedGoalFromARejectedGoal() throws Exception {
        try (var world = new TestTerrain()) {
            for (int z = -3; z <= 3; z++) {
                world.block(1, 64, z, 1);
                world.block(1, 65, z, 1);
            }
            var sealed = route(world, new RouteParam(BOUNDS, TARGET));
            assertEquals(UNREACHABLE, sealed.getStatus());
            assertRejected(sealed, new RouteRejection(SEARCH, null));
            assertTrue(sealed.getBlocked().contains(TOO_HIGH));
            assertTrue(sealed.getExpanded() > 0);

            world.unloaded.add(new Coords(1, 65, 2));
            var incomplete = route(world, new RouteParam(BOUNDS, TARGET));
            assertEquals(INSUFFICIENT_DATA, incomplete.getStatus());
            assertRejected(incomplete, new RouteRejection(SEARCH, UNKNOWN));
        }
    }

    @Test public void preservesAValidExactGoalEvenWithinGeometryEpsilonOfAnotherNode() throws Exception {
        try (var world = new TestTerrain()) {
            var almostStart = new Vec3d(.5 + 1.e-9, 64, .5 + 1.e-9);
            var route = route(world, new RouteParam(BOUNDS, almostStart));
            assertEquals(REACHED, route.getStatus());
            assertNull(route.getRejection());
            assertEquals(almostStart, route.getSelectedTarget());
            assertEquals(almostStart, route.getSimplified().get(0).getTo());
        }
    }

    private static RouteResult route(TestTerrain world, RouteParam request) throws Exception {
        return world.await(world.queue.submit(new RouteQuery(world.sampler), request));
    }

    private static void assertRejected(RouteResult result, RouteRejection rejection) {
        assertEquals(rejection, result.getRejection());
        assertNull(result.getSelectedTarget());
        assertTrue(result.getSteps().isEmpty());
        assertTrue(result.getSimplified().isEmpty());
    }
}
