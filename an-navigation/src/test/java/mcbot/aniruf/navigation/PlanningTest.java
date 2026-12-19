package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.TestTerrain.BOUNDS;
import static mcbot.aniruf.navigation.enums.SearchStatus.*;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.clearance.Clearance;
import mcbot.aniruf.navigation.common.Search;
import mcbot.aniruf.navigation.cost.TravelCost;
import mcbot.aniruf.navigation.exception.NavigationException;
import mcbot.aniruf.navigation.explore.ExploreQuery;
import mcbot.aniruf.navigation.explore.domain.ExploreParam;
import mcbot.aniruf.navigation.reachable.ReachableQuery;
import mcbot.aniruf.navigation.reachable.domain.Landing;
import mcbot.aniruf.navigation.reachable.domain.ReachableParam;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.Traversal;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;
import org.junit.Test;

public class PlanningTest {
    private static final Vec3d START = new Vec3d(.5, 64, .5);

    @Test public void sharedFrameSamplesEachColumnOnceForAllThreeSearches() throws Exception {
        try (var world = new TestTerrain()) {
            var destination = new Vec3d(2.5, 64, .5);
            var route = world.queue.submit(new RouteQuery(world.sampler), new RouteParam(BOUNDS, destination));
            var range = world.queue.submit(new ReachableQuery(world.sampler), new ReachableParam(BOUNDS, List.of()));
            var explore = world.queue.submit(new ExploreQuery(world.sampler), new ExploreParam(BOUNDS));
            world.await(CompletableFuture.allOf(route, range, explore));
            assertEquals(891, world.cells);
            assertEquals(891, world.shapes);
            assertEquals(1, world.geometry);
            assertEquals(route.get().getSampling(), range.get().getSampling());
            assertEquals(route.get().getSampling(), explore.get().getSampling());
            assertEquals(REACHED, route.get().getStatus());
            assertEquals(2., route.get().getCost(), 0);
            assertTrue(route.get().getExpanded() <= 3);
            assertTrue(route.get().getSteps().size() <= 2);
            assertEquals(1, route.get().getSimplified().size());
            assertEquals(COMPLETE, range.get().getStatus());
            assertEquals(49, range.get().getExpanded().intValue());
            assertEquals(49, range.get().getLandings().size());
            assertEquals(COMPLETE, explore.get().getStatus());
            assertEquals(49, explore.get().getExpanded().intValue());
            assertEquals(49, explore.get().getVisited().size());
            for (var point : explore.get().getVisited()) {
                var p = point.getFeet();
                assertEquals(Math.max(Math.abs(p.x() - .5), Math.abs(p.z() - .5)), point.getDepth(), 0);
            }
        }
    }

    @Test public void mixedTargetsRetainTheirIndividualStatusOrderAndDuplicates() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(1, 64, 0, 1);
            world.unloaded.add(new Coords(-3, 64, 0));
            var query = new ReachableQuery(world.sampler);
            var targets = new ArrayList<>(List.of(START, new Vec3d(1.5, 64, .5), new Vec3d(4.5, 64, .5),
                    new Vec3d(-2.5, 64, .5), new Vec3d(3.5, 64, 2.5), START));
            var limit = new NavigationBounds(3, 2, 2, 1);
            var partial = world.queue.submit(query, new ReachableParam(limit, targets));
            var unlimited = world.queue.submit(query, new ReachableParam(BOUNDS, targets));
            targets.clear(); // prepare() has already frozen each request.
            var a = world.await(partial);
            var b = world.await(unlimited);
            assertEquals(BUDGET_EXHAUSTED, a.getStatus());
            assertEquals(1, a.getExpanded().intValue());
            assertEquals(List.of(REACHED, UNREACHABLE, INSUFFICIENT_DATA, INSUFFICIENT_DATA,
                    BUDGET_EXHAUSTED, REACHED), a.getLandings().stream().map(Landing::getStatus).toList());
            assertNull(a.getLandings().get(4).getCost());
            assertEquals(INSUFFICIENT_DATA, b.getStatus());
            assertEquals(List.of(REACHED, UNREACHABLE, INSUFFICIENT_DATA, INSUFFICIENT_DATA, REACHED, REACHED),
                    b.getLandings().stream().map(Landing::getStatus).toList());
            assertTrue(b.getExpanded() <= 49);
            assertEquals(890, world.shapes);
        }
    }

    @Test public void unknownLandingDoesNotChangeOtherTargetsBehindAWall() throws Exception {
        try (var world = new TestTerrain()) {
            // This landing fits the requested column, but its footprint crosses the sampling boundary.
            assertIsolatedGoal(world, new Vec3d(-2.9, 64, .5));
        }
    }

    @Test public void unknownApproachToAnExactLandingDoesNotChangeOtherTargets() throws Exception {
        try (var world = new TestTerrain()) {
            // Only the off-centre landing can use this ledge. The jump apex intersects the unknown
            // halo overhead, while both standing poses and every ordinary grid edge are clear.
            world.blocks.put(new Coords(-2, 64, 0), List.of(new Box3d(-2, 64, 0, -1.9, 65, 1)));
            world.unloaded.add(new Coords(-4, 68, 0));
            var ledge = new Vec3d(-2.2, 65, .5);
            assertIsolatedGoal(world, ledge);
            world.unloaded.clear();
            assertEquals(REACHED, route(world, ledge).getStatus());
        }
    }

    @Test public void unknownApproachToAGridCentreStillMakesTheFrontierIncomplete() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(-3, 64, 0, 1);
            world.unloaded.add(new Coords(-4, 68, 0));
            var result = world.await(world.queue.submit(new ReachableQuery(world.sampler),
                    new ReachableParam(BOUNDS, List.of())));
            assertEquals(INSUFFICIENT_DATA, result.getStatus());
            assertTrue(result.getBlocked().contains(Obstruction.UNKNOWN));
            assertEquals(48, result.getLandings().size());
        }
    }

    private static void assertIsolatedGoal(TestTerrain world, Vec3d unknown) throws Exception {
        for (int z = -3; z <= 3; z++) {
            world.block(1, 64, z, 1);
            world.block(1, 65, z, 1);
        }
        var behindWall = new Vec3d(2.5, 64, .5);
        var query = new ReachableQuery(world.sampler);
        var first = world.queue.submit(query, new ReachableParam(BOUNDS, List.of(behindWall)));
        var second = world.queue.submit(query, new ReachableParam(BOUNDS, List.of(unknown)));
        var both = world.queue.submit(query, new ReachableParam(BOUNDS, List.of(behindWall, unknown)));
        var reversed = world.queue.submit(query, new ReachableParam(BOUNDS, List.of(unknown, behindWall)));
        world.await(CompletableFuture.allOf(first, second, both, reversed));
        var a = first.get().getLandings().get(0);
        var b = second.get().getLandings().get(0);
        assertEquals(UNREACHABLE, a.getStatus());
        assertEquals(INSUFFICIENT_DATA, b.getStatus());
        assertEquals(List.of(a, b), both.get().getLandings());
        assertEquals(List.of(b, a), reversed.get().getLandings());
        assertEquals(INSUFFICIENT_DATA, both.get().getStatus());
        assertTrue(both.get().getBlocked().contains(Obstruction.UNKNOWN));
        assertEquals(891, world.cells);
    }

    @Test public void distinguishesClosedWallUnloadedFrontierBudgetAndAlreadyThere() throws Exception {
        try (var world = new TestTerrain()) {
            var destination = new Vec3d(2.5, 64, .5);
            var origin = route(world, START);
            assertEquals(REACHED, origin.getStatus());
            assertEquals(0, origin.getCost(), 0);
            assertTrue(origin.getSteps().isEmpty());
            var low = new NavigationBounds(3, 2, 2, 1);
            var query = new RouteQuery(world.sampler);
            var budget = world.await(world.queue.submit(query, new RouteParam(low, destination)));
            assertEquals(BUDGET_EXHAUSTED, budget.getStatus());
            assertNull(budget.getCost());
            assertEquals(1, budget.getExpanded().intValue());
            for (int z = -3; z <= 3; z++) {
                world.block(1, 64, z, 1);
                world.block(1, 65, z, 1);
            }
            var blocked = route(world, destination);
            assertEquals(UNREACHABLE, blocked.getStatus());
            assertTrue(blocked.getBlocked().contains(Obstruction.TOO_HIGH));
            world.unloaded.add(new Coords(1, 64, 2));
            assertEquals(INSUFFICIENT_DATA, route(world, destination).getStatus());
        }
    }

    @Test public void raisedLandingsKeepOfferedStepOrJumpMovementOnReconstruction() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(1, 64, 0, 1);
            world.block(1, 65, 0, 1);
            world.block(1, 65, 0, 0);
            var jumpGoal = new Vec3d(1.5, 65, .5);
            var jump = route(world, jumpGoal);
            verify(world.snapshot(), jump, jumpGoal);
            assertFalse(jump.getSteps().isEmpty());
            var hop = jump.getSteps().get(jump.getSteps().size() - 1);
            assertEquals(JUMP, hop.getMovement());
            assertEquals(JUMP, new Traversal(world.snapshot()).between(hop.getFrom(), hop.getTo()));
        }
    }

    @Test public void simplificationCannotCutWallsUnsupportedGroundOrVerticalTransitions() throws Exception {
        try (var world = new TestTerrain()) {
            var end = new Vec3d(3.5, 64, .5);
            world.block(1, 63, 0, 0);
            var gap = route(world, end);
            assertTrue(gap.getSimplified().size() > 1);
            verify(world.snapshot(), gap, end);
            world.block(1, 63, 0, 1);
            world.block(1, 64, 0, 1);
            world.block(1, 65, 0, 1);
            var wall = route(world, end);
            assertTrue(wall.getSimplified().size() > 1);
            verify(world.snapshot(), wall, end);
            world.block(1, 65, 0, 0);
            var top = new Vec3d(1.5, 65, .5);
            var jump = route(world, top);
            verify(world.snapshot(), jump, top);
            assertEquals(JUMP, jump.getSimplified().get(0).getMovement());
            world.body = new Box3d(1.2, 65, .2, 1.8, 66.8, .8);
            var drop = route(world, end);
            verify(world.snapshot(), drop, end);
            assertEquals(DROP, drop.getSimplified().get(0).getMovement());
        }
    }

    @Test public void aStarAndDijkstraAgreeAcrossSeededMapsWithExactLandings() throws Exception {
        var random = new Random(76543);
        try (var world = new TestTerrain()) {
            for (int map = 0; map < 12; map++) {
                world.blocks.clear();
                for (int z = -3; z <= 3; z++) {
                    for (int x = -3; x <= 3; x++) {
                        if (x == 0 && z == 0) continue;
                        switch (random.nextInt(8)) {
                            case 0 -> world.block(x, 63, z, 0);
                            case 1 -> world.block(x, 64, z, .5);
                            case 2 -> world.block(x, 64, z, 1);
                            case 3 -> world.block(x, 64, z, 1.5);
                        }
                    }
                }
                var terrain = world.snapshot();
                var goals = List.of(new Vec3d(-2.5, 64, .5), new Vec3d(.5, 64, 3.5),
                        new Vec3d(3.5, 64, 3.5), new Vec3d(.88, 64, 1.45));
                var dijkstra = Search.dijkstra(terrain, goals);
                for (int i = 0; i < goals.size(); i++) {
                    var aStar = Search.aStar(terrain, goals.get(i));
                    assertEquals(dijkstra.targetStatus(i), aStar.status());
                    if (aStar.status() == REACHED) {
                        assertEquals(dijkstra.cost(dijkstra.target(i)), aStar.cost(aStar.target(0)), 1.e-9);
                        verify(terrain, route(world, goals.get(i)), goals.get(i));
                    }
                    assertTrue(aStar.expanded() <= BOUNDS.getMaxExpanded());
                }
            }
        }
    }

    @Test public void directedConnectivityAndPartialRangesOnlyIncludeSettledNodes() throws Exception {
        try (var world = new TestTerrain()) {
            for (int z = -3; z <= 3; z++) {
                for (int x = 1; x <= 3; x++) {
                    world.block(x, 63, z, 0);
                    world.block(x, 61, z, 1);
                }
            }
            var explore = new ExploreQuery(world.sampler);
            var forward = world.await(world.queue.submit(explore, new ExploreParam(BOUNDS)));
            assertEquals(49, forward.getVisited().size());
            assertTrue(forward.getVisited().stream().anyMatch(p -> p.getFeet().y() == 62 && p.getDepth() == 1));
            var limited = new NavigationBounds(3, 2, 2, 4);
            var range = new ReachableQuery(world.sampler);
            var partial = world.await(world.queue.submit(range, new ReachableParam(limited, List.of())));
            assertEquals(BUDGET_EXHAUSTED, partial.getStatus());
            assertEquals(4, partial.getLandings().size());
            world.body = new Box3d(1.2, 62, .2, 1.8, 63.8, .8);
            var reverse = world.await(world.queue.submit(explore, new ExploreParam(BOUNDS)));
            assertEquals(COMPLETE, reverse.getStatus());
            assertEquals(21, reverse.getVisited().size());
            assertTrue(reverse.getVisited().stream().allMatch(p -> p.getFeet().y() == 62));
        }
    }

    @Test public void rejectsInvalidLimitsAndCancellationStopsSampling() {
        try (var world = new TestTerrain()) {
            var query = new RouteQuery(world.sampler);
            assertThrows(NavigationException.class, () -> query.prepare(new RouteParam(
                    new NavigationBounds(999, 2, 2, 1), START)));
            assertThrows(NavigationException.class, () -> query.prepare(new RouteParam(
                    BOUNDS, new Vec3d(Double.NaN, 0, 0))));
            // A clear adjacent edge can now finish inline, so force a pending terrain scan.
            world.block(1, 64, 0, 1);
            var future = world.queue.submit(query, new RouteParam(BOUNDS, new Vec3d(1.5, 64, .5)));
            world.queue.tick(1);
            assertEquals(12 * 11, world.cells);
            assertTrue(future.cancel(false));
            world.queue.tick(2);
            assertEquals(12 * 11, world.cells);
        }
    }

    private static RouteResult route(TestTerrain world, Vec3d goal) throws Exception {
        return world.await(world.queue.submit(new RouteQuery(world.sampler), new RouteParam(BOUNDS, goal)));
    }

    private static void verify(TerrainSnapshot terrain, RouteResult result, Vec3d goal) {
        assertEquals(REACHED, result.getStatus());
        var traversal = new Traversal(terrain);
        var check = new Clearance(terrain);
        for (var path : List.of(result.getSteps(), result.getSimplified())) {
            var previous = result.getSampling().getStart();
            double cost = 0;
            for (var step : path) {
                assertEquals(previous, step.getFrom());
                assertNull(check.stand(step.getTo()));
                assertEquals(step.getMovement(), traversal.between(previous, step.getTo()));
                cost += TravelCost.edge(previous, step.getTo(), step.getMovement());
                previous = step.getTo();
            }
            assertEquals(goal, previous);
            if (path == result.getSteps()) assertTrue(cost <= result.getCost() + 1.e-9);
        }
    }
}
