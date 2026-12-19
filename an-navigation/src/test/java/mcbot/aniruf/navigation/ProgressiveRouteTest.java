package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.enums.SearchStatus.*;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.posture.domain.PostureParam;
import mcbot.aniruf.posture.domain.PostureResult;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;
import org.junit.Test;

/** Real queue slices, frame cache, production column reads and detached route workers. */
public class ProgressiveRouteTest {
    private static final NavigationBounds BOUNDS = new NavigationBounds(13, 3, 3, 8192);
    private static final RoutePolicy POLICY = new RoutePolicy(2, 3, 0., 0.);
    private static final Vec3d END = new Vec3d(14.5, 64, 5.5);
    private static final int FULL = 29 * 29;
    private static final int LOCAL = 20 * 11;

    private TestTerrain world() {
        var world = new TestTerrain();
        world.body = new Box3d(3.2, 64, 5.2, 3.8, 65.8, 5.8);
        return world;
    }

    private CompletableFuture<RouteResult> submit(TestTerrain world, Vec3d goal) {
        return world.queue.submit(new RouteQuery(world.sampler), new RouteParam(BOUNDS, goal, POLICY));
    }

    private void gap(TestTerrain world, int lastZ) {
        for (int x = 4; x <= 7; x++) {
            for (int z = -8; z <= lastZ; z++) {
                world.block(x, 63, z, 0);
                world.types.put(new Coords(x, 63, z), "air");
            }
        }
    }

    private void checkReads(TestTerrain world, RouteResult route, int columns) {
        assertEquals(columns, world.columns.size());
        assertEquals(columns, new HashSet<>(world.columns).size());
        assertEquals(columns * 13, world.cells);
        assertEquals(world.cells, route.getSampling().getCells().intValue());
        assertEquals((columns + 11) / 12, world.columnsPerTick.size());
        assertTrue(world.columnsPerTick.values().stream().allMatch(n -> n <= 12));
        assertEquals(world.columnsPerTick.keySet().stream().min(Long::compare).get(), route.getSampling().getFirstTick());
        assertEquals(world.columnsPerTick.keySet().stream().max(Long::compare).get(), route.getSampling().getLastTick());
    }

    @Test public void oneBlockMoveChecksOnlyTheTwoFootprintsAndHaloInOneTick() throws Exception {
        try (var world = world()) {
            var bounds = new NavigationBounds(3, 3, 3, 8192);
            var param = new RouteParam(bounds, new Vec3d(4.5, 64, 5.5), POLICY);
            var result = world.await(world.queue.submit(new RouteQuery(world.sampler), param));
            assertEquals(REACHED, result.getStatus());
            assertEquals(4.65, result.getCost(), 1.e-9);
            assertEquals(1L, world.tick);
            checkReads(world, result, 12);
        }
    }

    @Test public void flatRouteAndLegacyWalkShareExactlyFourSamplingSlices() throws Exception {
        try (var world = world()) {
            var policy = submit(world, END);
            var ordinary = world.queue.submit(new RouteQuery(world.sampler), new RouteParam(BOUNDS, END));
            world.await(CompletableFuture.allOf(policy, ordinary));
            var result = policy.get();
            assertEquals(REACHED, result.getStatus());
            assertEquals(51.15, result.getCost(), 1.e-9);
            assertEquals(11., ordinary.get().getCost(), 1.e-9);
            assertEquals(11, result.getSteps().size());
            assertEquals(12, result.getExpanded().intValue());
            assertEquals(1, result.getSimplified().size());
            assertEquals(result.getSteps(), ordinary.get().getSteps());
            assertEquals(result.getSampling(), ordinary.get().getSampling());
            assertEquals(0, result.getSampling().getUnknownCells().intValue());
            assertEquals(Map.of(1L, 12, 2L, 12, 3L, 12, 4L, 6), world.columnsPerTick);
            assertEquals(546, world.shapes);
            checkReads(world, result, 42);
        }
    }

    @Test public void flatRelayKeepsTheDirectProbeAndStaysInsideTheSampledBodyMargin() throws Exception {
        try (var world = world()) {
            world.body = new Box3d(3.468, 64, 5.2, 4.068, 65.8, 5.8);
            var bounds = new NavigationBounds(16, 3, 3, 8192);
            var target = new Vec3d(19.768, 64, 5.5);
            var request = RouteQuery.walkingLeg(new RouteParam(bounds, target), world.body);
            var result = world.await(world.queue.submit(new RouteQuery(world.sampler), request));
            assertEquals(REACHED, result.getStatus());
            assertEquals(new Vec3d(18.768, 64, 5.5), result.getSelectedTarget());
            assertEquals(1, result.getSimplified().size());
            checkReads(world, result, 19 * 3);
        }
    }

    @Test public void relayUsesAnAdjacentLandingWithoutResamplingTheFailedStraightProbe() throws Exception {
        try (var world = world()) {
            world.block(18, 63, 5, 0);
            var bounds = new NavigationBounds(16, 3, 3, 8192);
            var request = RouteQuery.walkingLeg(new RouteParam(bounds, new Vec3d(30, 64, 5.5)), world.body);
            var result = world.await(world.queue.submit(new RouteQuery(world.sampler), request));
            assertEquals(REACHED, result.getStatus());
            assertEquals(new Vec3d(17.5, 64, 5.5), result.getSelectedTarget());
            assertTrue(result.getSteps().stream().allMatch(s -> s.getMovement() == WALK));
            checkReads(world, result, 23 * 11);
        }
    }

    @Test public void fallsBackToTheClosestKnownBankWellOutsideTheProjectedAnchor() throws Exception {
        try (var world = new TestTerrain()) {
            for (int z = -16; z <= 16; z++) {
                for (int y = 64; y < 66; y++) world.block(8, y, z, 1);
            }
            var target = new Vec3d(33.5, 64, .5);
            var request = RouteQuery.walkingLeg(new RouteParam(new NavigationBounds(16, 3, 3, 8192),
                    target, new RoutePolicy(2, 0, 0., 0.)), world.body, .15);
            var result = world.await(world.queue.submit(new RouteQuery(world.sampler), request));
            assertEquals(REACHED, result.getStatus());
            assertEquals(target, request.getApproach().getTarget());
            var bank = new Vec3d(7.5, 64, .5);
            assertEquals(bank, result.getSelectedTarget());
            assertTrue(bank.distanceTo(request.getSelection().getAnchor().getAnchor()) > 7);
            assertEquals(List.of(new RouteStep(new Vec3d(.5, 64, .5), bank, WALK)), result.getSimplified());
            assertTrue(result.getExpanded() <= 33 * 33);
            checkReads(world, result, 35 * 35);
        }
    }

    @Test public void budgetUnknownAndBorderCannotAuthorizeAnUnverifiedLanding() throws Exception {
        for (var status : List.of(BUDGET_EXHAUSTED, INSUFFICIENT_DATA, UNREACHABLE)) {
            try (var world = new TestTerrain()) {
                var bounds = new NavigationBounds(6, 3, 3, status == BUDGET_EXHAUSTED ? 2 : 128);
                var target = status == UNREACHABLE ? new Vec3d(125.5, 64, .5) : new Vec3d(4.5, 68, .5);
                if (status == INSUFFICIENT_DATA) {
                    for (int z = -6; z <= 6; z++) world.unloaded.add(new Coords(2, 64, z));
                }
                var request = RouteQuery.walkingLeg(new RouteParam(bounds, target), world.body, .15);
                var result = world.await(world.queue.submit(new RouteQuery(world.sampler), request));
                assertEquals(result.toString(), status, result.getStatus());
                assertNull(result.getSelectedTarget());
                assertTrue(result.getSimplified().isEmpty());
                if (status == BUDGET_EXHAUSTED) assertEquals(2, result.getExpanded().intValue());
                if (status == UNREACHABLE) assertEquals(Obstruction.OUTSIDE, result.getRejection().getObstruction());
                if (status == INSUFFICIENT_DATA) assertEquals(Obstruction.UNKNOWN, result.getRejection().getObstruction());
            }
        }
    }

    @Test public void fractionalFeetPreserveBothEndpointsAndTheNextRequestReadsFreshTerrain() throws Exception {
        try (var world = world()) {
            world.body = new Box3d(3.2393, 64, 5.2, 3.8393, 65.8, 5.8);
            var goal = new Vec3d(14.5393, 64, 5.5);
            var result = world.await(submit(world, goal));
            assertEquals(REACHED, result.getStatus());
            assertEquals(3.5393, result.getSteps().get(0).getFrom().x(), 1.e-10);
            assertEquals(4.5, result.getSteps().get(0).getTo().x(), 0);
            assertEquals(goal, result.getSteps().get(10).getTo());
            checkReads(world, result, 42);
            world.unloaded.add(new Coords(14, 64, 5));
            var updated = world.await(submit(world, goal));
            assertEquals(INSUFFICIENT_DATA, updated.getStatus());
            assertEquals(1, updated.getSampling().getUnknownCells().intValue());
            assertEquals(FULL * 13, updated.getSampling().getCells().intValue());
            assertEquals((42 + FULL) * 13, world.cells);
        }
    }

    @Test public void diagonalFootprintChecksProtrusionsFromNeighbouringColumns() throws Exception {
        try (var world = world()) {
            var goal = new Vec3d(11.5, 64, 13.5);
            // The body touches (6,9) while crossing the corner at (7,9).
            world.blocks.put(new Coords(5, 64, 9), List.of(new Box3d(5, 64, 9, 6.95, 66, 10)));
            var result = world.await(submit(world, goal));
            assertEquals(REACHED, result.getStatus());
            assertTrue(world.columns.contains(new Coords(5, 59, 9)));
            assertTrue(result.getCost() > Math.sqrt(128) * 4.65);
            assertTrue(result.getSimplified().size() > 1);
        }
    }

    @Test public void reachesMixedTerrainAfterFullFallbackWithoutReadingAnyColumnTwice() throws Exception {
        try (var world = world()) {
            gap(world, 18);
            for (int x = 12; x <= 16; x++) {
                for (int z = -8; z <= 18; z++) {
                    world.block(x, 64, z, 1);
                    world.block(x, 65, z, 1);
                }
            }
            var result = world.await(submit(world, new Vec3d(14.5, 66, 5.5)));
            assertEquals(REACHED, result.getStatus());
            assertEquals(116.85, result.getCost(), 1.e-9);
            assertEquals(List.of(BRIDGE, BRIDGE, PARKOUR, WALK, PILLAR, JUMP, WALK),
                    result.getSimplified().stream().map(RouteStep::getMovement).toList());
            checkReads(world, result, FULL);
        }
    }

    @Test public void choosesTheCheaperSideWalkEvenWhenTheNarrowBridgeWouldSucceed() throws Exception {
        try (var world = world()) {
            gap(world, 7);
            var result = world.await(submit(world, END));
            assertEquals(REACHED, result.getStatus());
            assertEquals(68.15, result.getCost(), .01);
            assertTrue(result.getSteps().stream().allMatch(s -> s.getMovement() == WALK));
            assertTrue(result.getSteps().stream().anyMatch(s -> s.getTo().z() == 8.5));
            assertFalse(result.getBlocked().contains(Obstruction.UNKNOWN));
            assertEquals(0, result.getSampling().getUnknownCells().intValue());
            checkReads(world, result, LOCAL);
        }
    }

    @Test public void cheaperWalkBeyondTheLocalHaloBeatsTheSuccessfulLocalBridge() throws Exception {
        try (var world = world()) {
            gap(world, 9);
            var result = world.await(submit(world, END));
            assertEquals(REACHED, result.getStatus());
            assertTrue(result.getCost() < 90.85);
            assertTrue(result.getSteps().stream().allMatch(s -> s.getMovement() == WALK));
            assertTrue(result.getSteps().stream().anyMatch(s -> s.getTo().z() == 10.5));
            checkReads(world, result, FULL);
        }
    }

    @Test public void anExpansionLimitStillAppliesToDirectAndLocalProbes() throws Exception {
        try (var world = world()) {
            var query = new RouteQuery(world.sampler);
            var bounds = new NavigationBounds(13, 3, 3, 1);
            var result = world.await(world.queue.submit(query, new RouteParam(bounds, END, POLICY)));
            assertEquals(BUDGET_EXHAUSTED, result.getStatus());
            assertEquals(1, result.getExpanded().intValue());
            checkReads(world, result, FULL);
        }
    }

    @Test public void contentionRetriesTheUnpaidColumnAndLeavesRoomForALightRead() throws Exception {
        try (var world = world()) {
            var query = new RouteQuery(world.sampler);
            var routes = new ArrayList<CompletableFuture<RouteResult>>();
            for (int vertical = 0; vertical <= 3; vertical++) {
                var bounds = new NavigationBounds(13, vertical, 3, 8192);
                routes.add(world.queue.submit(query, new RouteParam(bounds, END, POLICY)));
            }
            var light = world.queue.submit(ignored -> frame -> QueryStep.ready(
                    frame.read(PostureResult.class, "light", 1, () -> new PostureResult(frame.tick(), null, null))),
                    new PostureParam(false));
            world.queue.tick(++world.tick);
            assertTrue(light.isDone());
            assertTrue(2 * world.cells <= QueryLimits.UNITS_PER_TICK - QueryLimits.PENDING);
            assertEquals(12, world.columns.size());
            world.await(CompletableFuture.allOf(routes.toArray(CompletableFuture[]::new)));
            assertEquals(42 * 4, new HashSet<>(world.columns).size());
            assertEquals(42 * 4, world.columns.size());
            for (var route : routes) assertEquals(REACHED, route.get().getStatus());
        }
    }
}
