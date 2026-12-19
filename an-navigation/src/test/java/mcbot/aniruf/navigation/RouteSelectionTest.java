package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.TestTerrain.BOUNDS;
import static mcbot.aniruf.navigation.enums.SearchStatus.*;
import static mcbot.aniruf.navigation.route.enums.RouteRejectionStage.*;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.*;
import static org.junit.Assert.*;

import java.util.HashSet;
import java.util.List;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.exception.NavigationException;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.route.domain.RouteAnchor;
import mcbot.aniruf.navigation.route.domain.RouteDirection;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteRejection;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteSelectionParam;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import org.junit.Test;

public class RouteSelectionTest {
    private static final Vec3d START = new Vec3d(.5, 64, .5);
    private static final Vec3d EAST = new Vec3d(1, 0, 0);

    @Test public void flatSelectionUsesOneSnapshotAndReturnsItsOwnSimplifiedRoute() throws Exception {
        try (var world = new TestTerrain()) {
            var result = select(world, directed(3., 2., 3., 10., 0.));
            assertEquals(REACHED, result.getStatus());
            assertEquals(new Vec3d(2.5, 64, .5), result.getSelectedTarget());
            assertEquals(2., result.getCost(), 1.e-9);
            assertTrue(result.getSteps().size() <= 2);
            var expected = new RouteStep(START, result.getSelectedTarget(), WALK);
            assertEquals(List.of(expected), result.getSimplified());
            assertNull(result.getRejection());
            assertEquals(1, world.geometry);
            assertEquals(81, world.columns.size());
            assertEquals(81, new HashSet<>(world.columns).size());
            assertEquals(891, world.cells);
            assertEquals(world.cells, world.shapes);
            assertEquals(world.cells, result.getSampling().getCells().intValue());
            assertTrue(result.getExpanded() <= 49);
        }
    }

    @Test public void unconstrainedDirectionStillRequiresMeaningfulDisplacement() throws Exception {
        try (var world = new TestTerrain()) {
            var result = select(world, new RouteSelectionParam(3., 1.5, 3.));
            assertEquals(REACHED, result.getStatus());
            var displacement = result.getSelectedTarget().subtract(START);
            assertTrue(displacement.horizontalDistanceSquared() >= 1.5 * 1.5);
            assertTrue(displacement.horizontalDistanceSquared() <= 3. * 3.);
            assertTrue(result.getCost() <= 3.);
        }
    }

    @Test public void turnsAroundAWallWithoutChoosingCheaperWrongDirections() throws Exception {
        try (var world = new TestTerrain()) {
            wall(world, 1, -3, 0);
            var cheap = select(world, directed(3., 2., 3., 10., 0.));
            assertNoLanding(cheap, UNREACHABLE);
            var detour = select(world, directed(3., 2., 5., 10., 0.));
            assertEquals(REACHED, detour.getStatus());
            assertEquals(new Vec3d(2.5, 64, .5), detour.getSelectedTarget());
            assertTrue(detour.getCost() > 2.);
            assertTrue(detour.getCost() <= 5.);
            assertTrue(detour.getSimplified().size() > 1);
            assertTrue(detour.getBlocked().contains(BLOCK_CLEARANCE));
            for (var step : detour.getSteps()) {
                assertTrue(step.getTo().subtract(START).x() >= 0);
            }
        }
    }

    @Test public void requiresForwardProjectionEvenWithinTheSectorAndDisplacementBounds() throws Exception {
        try (var world = new TestTerrain()) {
            var shortBudget = directed(3., 1.2, 1.5, 60., 0.);
            assertNoLanding(select(world, shortBudget), UNREACHABLE);
            var longerBudget = directed(3., 1.2, 2., 60., 0.);
            assertEquals(new Vec3d(2.5, 64, .5), select(world, longerBudget).getSelectedTarget());
        }
    }

    @Test public void onlyPermitsReverseOffsetsWithinTheWorldDirectionBudget() throws Exception {
        try (var world = new TestTerrain()) {
            wall(world, 1, -1, 1);
            wall(world, 0, -1, -1);
            wall(world, 0, 1, 1);
            assertNoLanding(select(world, directed(3., 2., 10., 10., 0.)), UNREACHABLE);
            var allowed = select(world, directed(3., 2., 10., 10., 1.));
            assertEquals(REACHED, allowed.getStatus());
            assertEquals(new Vec3d(2.5, 64, .5), allowed.getSelectedTarget());
            assertEquals(-.5, allowed.getSteps().get(0).getTo().x(), 0.);
            assertTrue(allowed.getSteps().stream().allMatch(step -> step.getTo().x() >= -.5));
        }
    }

    @Test public void freezesTheOriginalPositionAndDirectionAtSubmission() throws Exception {
        try (var world = new TestTerrain()) {
            world.body = new Box3d(1.2, 64, .2, 1.8, 65.8, .8);
            var selection = directed(2., 2., 1., 10., 0.);
            selection.setFrozenOrigin(START);
            var request = request(BOUNDS, selection);
            var future = world.queue.submit(new RouteQuery(world.sampler), request);
            selection.setFrozenOrigin(null);
            selection.setDirection(new RouteDirection(EAST.scale(-1), 10., 0.));
            request.setSelection(null);
            var result = world.await(future);
            assertEquals(REACHED, result.getStatus());
            assertEquals(new Vec3d(2.5, 64, .5), result.getSelectedTarget());
            assertEquals(1., result.getCost(), 1.e-9);

            world.body = new Box3d(3.2, 64, .2, 3.8, 65.8, .8);
            selection.setFrozenOrigin(START);
            assertNoLanding(select(world, selection), UNREACHABLE);
        }
    }

    @Test public void findsSlabHeightWithinAnchorToleranceAndAvoidsOccupiedTreeCentre() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(1, 64, 0, .5);
            world.block(2, 64, 0, .5);
            var slab = new Vec3d(2.5, 64.5, .5);
            var onSlope = new RouteSelectionParam(3., 0., 5.);
            onSlope.setAnchor(new RouteAnchor(slab, .2, .05, 0.));
            var incline = select(world, onSlope);
            assertEquals(REACHED, incline.getStatus());
            assertEquals(slab, incline.getSelectedTarget());
            assertEquals(STEP_UP, incline.getSteps().get(0).getMovement());

            world.block(1, 64, 0, 0);
            wall(world, 2, 0, 0);
            var trunk = new Vec3d(2.5, 64, .5);
            var exact = world.await(world.queue.submit(new RouteQuery(world.sampler), new RouteParam(BOUNDS, trunk)));
            assertEquals(new RouteRejection(GOAL, BLOCK_CLEARANCE), exact.getRejection());
            var byTree = new RouteSelectionParam(3., 0., 5.);
            byTree.setAnchor(new RouteAnchor(trunk, 1.1, .1, .7));
            var near = select(world, byTree);
            assertEquals(REACHED, near.getStatus());
            assertEquals(new Vec3d(1.5, 64, .5), near.getSelectedTarget());
            assertEquals(1., near.getCost(), 1.e-9);

            // The same exclusion still applies if the anchor is occupied only by an entity.
            world.block(2, 64, 0, 0);
            world.block(2, 65, 0, 0);
            assertEquals(near.getSelectedTarget(), select(world, byTree).getSelectedTarget());
            world.body = new Box3d(2.2, 64, .2, 2.8, 65.8, .8);
            var outOfCentre = select(world, byTree);
            assertEquals(REACHED, outOfCentre.getStatus());
            assertEquals(1., outOfCentre.getSelectedTarget().subtract(trunk).horizontalDistanceSquared(), 1.e-9);
            assertFalse(outOfCentre.getSteps().isEmpty());
            byTree.setAnchor(new RouteAnchor(trunk, .4, .1, .2));
            assertNoLanding(select(world, byTree), UNREACHABLE);
        }
    }

    @Test public void canFinishAtTheCurrentFeetWhenAlreadyWithinTheReferenceConstraints() throws Exception {
        try (var world = new TestTerrain()) {
            var near = new RouteSelectionParam(2., 0., 0.);
            near.setAnchor(new RouteAnchor(new Vec3d(1.5, 64, .5), 1.5, 0., .7));
            var result = select(world, near);
            assertEquals(REACHED, result.getStatus());
            assertEquals(START, result.getSelectedTarget());
            assertTrue(result.getSteps().isEmpty());
            assertTrue(result.getSimplified().isEmpty());
            assertEquals(0., result.getCost(), 0.);
        }
    }

    @Test public void narrowHallNeedsClearHeadroomAndCannotUseARouteBeyondTheRequestRadius() throws Exception {
        try (var world = new TestTerrain()) {
            for (int x = -3; x <= 3; x++) {
                wall(world, x, -1, -1);
                wall(world, x, 1, 1);
                world.block(x, 66, 0, 1);
            }
            world.block(1, 65, 0, 1);
            var selection = directed(3., 2., 5., 10., 0.);
            var sealed = select(world, selection);
            assertNoLanding(sealed, UNREACHABLE);
            assertTrue(sealed.getBlocked().contains(BLOCK_CLEARANCE));
            world.block(1, 65, 0, 0);
            assertEquals(REACHED, select(world, selection).getStatus());
        }
    }

    @Test public void missingDataAndExpansionLimitsNeverReturnUnverifiedLandings() throws Exception {
        try (var world = new TestTerrain()) {
            var selection = directed(3., 2., 3., 10., 0.);
            var limit = new NavigationBounds(3, 2, 2, 1);
            var limited = world.await(world.queue.submit(new RouteQuery(world.sampler), request(limit, selection)));
            assertNoLanding(limited, BUDGET_EXHAUSTED);
            assertEquals(1, limited.getExpanded().intValue());

            world.unloaded.add(new Coords(2, 64, 0));
            var missing = select(world, selection);
            assertNoLanding(missing, INSUFFICIENT_DATA);
            assertEquals(new RouteRejection(SEARCH, UNKNOWN), missing.getRejection());

            world.unloaded.clear();
            world.unloaded.add(new Coords(-3, 64, 0));
            var reached = select(world, selection);
            assertEquals(REACHED, reached.getStatus());
            assertEquals(1, reached.getSampling().getUnknownCells().intValue());
            assertNull(reached.getRejection());

            wall(world, 1, -3, 3);
            var blocked = select(world, selection);
            assertNoLanding(blocked, UNREACHABLE);
            assertFalse(blocked.getBlocked().contains(UNKNOWN));
        }
    }

    @Test public void constructionInSelectionStillRequiresKnownAirAndEnoughCostBudget() throws Exception {
        try (var world = new TestTerrain()) {
            for (int z = -3; z <= 3; z++) world.block(1, 63, z, 0);
            var selection = directed(3., 2., 5., 10., 0.);
            var result = select(world, selection);
            assertNoLanding(result, UNREACHABLE);
            assertTrue(result.getBlocked().contains(UNSUPPORTED));

            var action = new RouteParam(BOUNDS, null, new RoutePolicy(0, 10, 0., 0.));
            action.setSelection(selection);
            var query = new RouteQuery(world.sampler);
            assertNoLanding(world.await(world.queue.submit(query, action)), UNREACHABLE);
            for (int z = -3; z <= 3; z++) world.types.put(new Coords(1, 63, z), "air");
            assertNoLanding(world.await(world.queue.submit(query, action)), UNREACHABLE);
            action.setSelection(directed(3., 2., 6., 10., 0.));
            var bridge = world.await(world.queue.submit(query, action));
            assertEquals(REACHED, bridge.getStatus());
            assertEquals(BRIDGE, bridge.getSteps().get(0).getMovement());
        }
    }

    @Test public void allowingGapJumpsKeepsTheStraightRelayProbeOnFlatGround() throws Exception {
        try (var world = new TestTerrain()) {
            var exact = new RouteParam(new NavigationBounds(16, 3, 3, 8192), new Vec3d(24.5, 64, .5),
                    new RoutePolicy(2, 0, 0., 0.));
            var relay = RouteQuery.walkingLeg(exact, world.body);
            var result = world.await(world.queue.submit(new RouteQuery(world.sampler), relay));
            assertEquals(REACHED, result.getStatus());
            assertEquals(15., result.getCost(), 1.e-8);
            assertEquals(List.of(new RouteStep(START, new Vec3d(15.5, 64, .5), WALK)), result.getSimplified());
            assertEquals(18 * 3, world.columns.size());
        }
    }

    @Test public void explicitGapSelectionStillNeedsWidthRadiusAndOrdinaryCostBudget() throws Exception {
        try (var world = new TestTerrain()) {
            for (int x : List.of(1, 2)) {
                for (int z = -5; z <= 5; z++) {
                    world.block(x, 63, z, 0);
                    world.types.put(new Coords(x, 63, z), "air");
                }
            }
            var bounds = new NavigationBounds(5, 2, 2, 128);
            var query = new RouteQuery(world.sampler);
            var selection = directed(4., 2., 6., 10., 0.);
            var jump = new RouteParam(bounds, null, new RoutePolicy(2, 0, 0., 0.));
            jump.setSelection(selection);
            var result = world.await(world.queue.submit(query, jump));
            assertEquals(REACHED, result.getStatus());
            var landing = new Vec3d(3.5, 64, .5);
            assertEquals(landing, result.getSelectedTarget());
            assertEquals(List.of(new RouteStep(START, landing, PARKOUR)), result.getSimplified());
            assertTrue(result.getCost() > 5 && result.getCost() <= 6);
            assertEquals(1, world.geometry);
            assertEquals(new HashSet<>(world.columns).size(), world.columns.size());

            for (var policy : new RoutePolicy[]{null, new RoutePolicy(1, 0, 0., 0.), new RoutePolicy(2, 0, 0., 3.)}) {
                var restricted = new RouteParam(bounds, null, policy);
                restricted.setSelection(selection);
                assertNoLanding(world.await(world.queue.submit(query, restricted)), UNREACHABLE);
            }
            jump.setSelection(directed(4., 2., 5., 10., 0.));
            assertNoLanding(world.await(world.queue.submit(query, jump)), UNREACHABLE);
            jump.setSelection(directed(2., 2., 6., 10., 0.));
            assertNoLanding(world.await(world.queue.submit(query, jump)), UNREACHABLE);
        }
    }

    @Test public void validatesConstraintsBeforeSamplingAndRejectsMixedTargets() {
        try (var world = new TestTerrain()) {
            var query = new RouteQuery(world.sampler);
            for (var config : List.of(new RouteSelectionParam(Double.POSITIVE_INFINITY, 1., 2.),
                    new RouteSelectionParam(2., 0., 2.), new RouteSelectionParam(1., 2., 2.),
                    new RouteSelectionParam(2., 1., Double.NaN), directed(2., 1., 2., -1., 0.),
                    directed(2., 1., 2., 15., -1.))) {
                assertThrows(NavigationException.class, () -> query.prepare(request(BOUNDS, config)));
            }
            var config = new RouteSelectionParam(3., 1., 2.);
            config.setDirection(new RouteDirection(Vec3d.ZERO, 15., 1.));
            assertThrows(NavigationException.class, () -> query.prepare(request(BOUNDS, config)));
            config.setDirection(null);
            config.setAnchor(new RouteAnchor(START, 1., 1., 2.));
            assertThrows(NavigationException.class, () -> query.prepare(request(BOUNDS, config)));
            config.setAnchor(null);
            config.setFrozenOrigin(new Vec3d(0, Double.NaN, 0));
            assertThrows(NavigationException.class, () -> query.prepare(request(BOUNDS, config)));
            config.setFrozenOrigin(null);
            var both = new RouteParam(BOUNDS, START);
            both.setSelection(config);
            assertThrows(NavigationException.class, () -> query.prepare(both));
            assertEquals(0, world.geometry);
        }
    }

    private static RouteSelectionParam directed(double radius, double minimum, double maxCost, double angle,
            double reverse) {
        var selection = new RouteSelectionParam(radius, minimum, maxCost);
        selection.setDirection(new RouteDirection(EAST, angle, reverse));
        return selection;
    }

    private static RouteResult select(TestTerrain world, RouteSelectionParam selection) throws Exception {
        return world.await(world.queue.submit(new RouteQuery(world.sampler), request(BOUNDS, selection)));
    }

    private static RouteParam request(NavigationBounds bounds, RouteSelectionParam selection) {
        var request = new RouteParam(bounds, null);
        request.setSelection(selection);
        return request;
    }

    private static void wall(TestTerrain world, int x, int fromZ, int toZ) {
        for (int z = fromZ; z <= toZ; z++) {
            world.block(x, 64, z, 1);
            world.block(x, 65, z, 1);
        }
    }

    private static void assertNoLanding(RouteResult result, SearchStatus status) {
        assertEquals(status, result.getStatus());
        assertEquals(SEARCH, result.getRejection().getStage());
        assertNull(result.getSelectedTarget());
        assertNull(result.getCost());
        assertTrue(result.getSteps().isEmpty());
        assertTrue(result.getSimplified().isEmpty());
    }
}
