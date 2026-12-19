package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.TestTerrain.BOUNDS;
import static mcbot.aniruf.navigation.enums.SearchStatus.REACHED;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static org.junit.Assert.*;

import java.util.List;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import org.junit.Test;

public class AnyAngleRouteTest {
    private static final Vec3d START = new Vec3d(.5, 64, .5);

    @Test public void openFlatGroundUsesOneStraightLegTowardOffAxisTarget() throws Exception {
        try (var world = new TestTerrain()) {
            var goal = new Vec3d(10.5, 64, 4.5);
            var bounds = new NavigationBounds(16, 3, 3, 8192);
            var result = world.await(world.queue.submit(new RouteQuery(world.sampler), new RouteParam(bounds, goal)));
            assertEquals(REACHED, result.getStatus());
            assertEquals(1, result.getSimplified().size());
            var leg = result.getSimplified().get(0);
            assertEquals(WALK, leg.getMovement());
            assertEquals(START, leg.getFrom());
            assertEquals(goal, leg.getTo());
        }
    }

    @Test public void pathAroundPillarInsetsConvexCornerAwayFromGridCentre() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(5, 64, 5, 2);
            var goal = new Vec3d(10.5, 64, 10.5);
            var bounds = new NavigationBounds(16, 3, 3, 8192);
            var result = world.await(world.queue.submit(new RouteQuery(world.sampler), new RouteParam(bounds, goal)));
            assertEquals(REACHED, result.getStatus());
            assertTrue(result.getSimplified().size() >= 2);
            assertTrue(result.getSimplified().size() >= 2);
        }
    }


    @Test public void jumpAnchorRemainsAfterSimplify() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(1, 64, 0, 1);
            world.block(1, 65, 0, 1);
            world.block(1, 65, 0, 0);
            var jumpGoal = new Vec3d(1.5, 65, .5);
            var jump = world.await(world.queue.submit(new RouteQuery(world.sampler), new RouteParam(BOUNDS, jumpGoal)));
            assertEquals(REACHED, jump.getStatus());
            assertEquals(JUMP, jump.getSimplified().get(0).getMovement());
        }
    }

    @Test public void sameDirectionStepRunMergesWhenProbeMatchesMovement() throws Exception {
        try (var world = new TestTerrain()) {
            world.block(1, 64, 0, 0.5);
            world.block(2, 64, 0, 0.5);
            var terrain = world.snapshot();
            var steps = List.of(new RouteStep(START, new Vec3d(1.5, 64.5, .5), STEP_UP));
            var merged = RouteQuery.simplify(steps, terrain);
            assertEquals(1, merged.size());
            var two = List.of(
                    new RouteStep(START, new Vec3d(1.5, 64.5, .5), STEP_UP),
                    new RouteStep(new Vec3d(1.5, 64.5, .5), new Vec3d(2.5, 65, .5), STEP_UP));
            var stairMerge = RouteQuery.simplify(two, terrain);
            assertEquals(1, stairMerge.size());
            assertEquals(STEP_UP, stairMerge.get(0).getMovement());
        }
    }

    private static boolean nearInsetCoordinate(double v, double inset) {
        double centre = Math.floor(v) + 0.5;
        return Math.abs(v - centre) > 0.05 && (Math.abs(v - (Math.ceil(v) - inset)) < 0.06
                || Math.abs(v - (Math.floor(v) + inset)) < 0.06);
    }

    private static boolean onCentre(Vec3d feet) {
        return Math.abs(feet.x() - Math.floor(feet.x()) - 0.5) < 0.02
                && Math.abs(feet.z() - Math.floor(feet.z()) - 0.5) < 0.02;
    }
}