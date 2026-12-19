package mcbot.aniruf.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import mcbot.aniruf.navigation.route.RouteLanding;
import mcbot.aniruf.navigation.route.RouteRequest;
import mcbot.aniruf.navigation.route.domain.RouteAnchor;
import mcbot.aniruf.navigation.route.domain.RouteLandingParam;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.aniruf.navigation.route.domain.RouteRequestParam;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import org.junit.Test;

public class RouteRequestTest {
    private static final double ARRIVAL = 0.15;
    private static final Vec3d FEET = new Vec3d(.5, 64, .5);
    private static final Box3d BODY = new Box3d(.2, 64, .2, .8, 65.8, .8);
    private static final Vec3d EAST = new Vec3d(0, 0, 1);

    @Test public void rejectsOnlyPrivateExactTargetsOutsideTheSample() {
        assertTrue(RouteRequest.rejectsRange(exact(new Vec3d(20.5, 64, .5), false)));
        assertTrue(RouteRequest.rejectsRange(exact(new Vec3d(1.5, 68, .5), false)));
        assertFalse(RouteRequest.rejectsRange(exact(new Vec3d(20.5, 64, .5), true)));
        assertFalse(RouteRequest.rejectsRange(exact(new Vec3d(1.5, 68, .5), true)));
        assertFalse(RouteRequest.rejectsRange(goal(4, 4, false, null, null, 0)));
    }

    @Test public void packagesExploreSelectionWithoutCallingAWalkingLeg() {
        var choice = RouteRequest.begin(goal(4, 4, false, EAST, null, 0));
        var request = choice.getRequest();
        assertFalse(choice.isRelay());
        assertNull(request.getTarget());
        assertNull(request.getApproach());
        var selection = request.getSelection();
        assertEquals(4., selection.getRadius(), 0);
        assertEquals(8., selection.getMaxCost(), 0);
        assertEquals(Math.max(Math.max(.5, 2 - ARRIVAL) + ARRIVAL, 0), selection.getMinDisplacement(), 0);
        assertEquals(FEET, selection.getFrozenOrigin());
        assertEquals(45., selection.getDirection().getHalfAngleDegrees(), 0);
        assertEquals(.75, selection.getDirection().getMaxReverseDisplacement(), 0);
        assertEquals(6, request.getBounds().getRadius().intValue());
        assertEquals(3, request.getBounds().getVerticalRadius().intValue());
    }

    @Test public void raisesTheSearchMinimumByProgressAlreadyMade() {
        var selection = RouteRequest.begin(goal(4, 4, false, null, null, 3)).getRequest().getSelection();
        assertEquals(3., selection.getMinDisplacement(), 0);
    }

    @Test public void referenceTravelUsesTheSuppliedRadiusAndNoMinimum() {
        var choice = RouteRequest.begin(goal(2, 12, true, null, new RouteAnchor(new Vec3d(5, 64, .5), 2., 2., .75), 4));
        var selection = choice.getRequest().getSelection();
        assertFalse(choice.isRelay());
        assertEquals(12., selection.getRadius(), 0);
        assertEquals(24., selection.getMaxCost(), 0);
        assertEquals(0., selection.getMinDisplacement(), 0);
        assertEquals(14, choice.getRequest().getBounds().getRadius().intValue());
    }

    @Test public void publicExactLegDelegatesToWalkingAndMarksAClimbAsRelay() {
        var near = RouteRequest.begin(exact(new Vec3d(2.5, 64, .5), true));
        assertFalse(near.isRelay());
        assertNotNull(near.getRequest().getApproach());
        assertNull(near.getRequest().getSelection());
        assertEquals(new Vec3d(2.5, 64, .5), near.getRequest().getTarget());

        var climb = RouteRequest.begin(exact(new Vec3d(1.5, 68, .5), true));
        assertTrue(climb.isRelay());
        assertNotNull(climb.getRequest().getSelection());
        assertNull(climb.getRequest().getTarget());
        assertNotNull(climb.getRequest().getApproach());

        var far = RouteRequest.begin(exact(new Vec3d(40.5, 64, .5), true));
        assertTrue(far.isRelay());
        assertNull(far.getRequest().getTarget());
        assertNotNull(far.getRequest().getSelection());
        assertNotNull(far.getRequest().getApproach());
    }

    @Test public void privateExactKeepsTheTargetWithoutALandingSelection() {
        var choice = RouteRequest.begin(exact(new Vec3d(2.5, 64, .5), false));
        assertFalse(choice.isRelay());
        assertNull(choice.getRequest().getSelection());
        assertNull(choice.getRequest().getApproach());
        assertEquals(new Vec3d(2.5, 64, .5), choice.getRequest().getTarget());
    }

    @Test public void prefetchUsesAFixedWindowUntilAPolicyIsRetained() {
        var open = RouteRequest.prefetch(exact(new Vec3d(10.5, 64, .5), true));
        assertEquals(16, open.getBounds().getRadius().intValue());
        var retained = new RouteRequestParam(FEET, new Vec3d(10.5, 64, .5), null, FEET, null, null, false, null,
                null, true, false, null, new RoutePolicy(0, 0, 0., 0.), BODY, 1.8, null, ARRIVAL);
        var next = RouteRequest.prefetch(retained);
        assertEquals(12, next.getBounds().getRadius().intValue());
        assertEquals(3, next.getBounds().getVerticalRadius().intValue());
    }

    @Test public void executionAcceptsTheLooserExplorationRingAndTheSuppliedTravelRadius() {
        assertTrue(RouteLanding.accepts(landing(4, 4, false, null, new Vec3d(.5, 64, 3.5))));
        assertFalse(RouteLanding.accepts(landing(4, 4, false, null, new Vec3d(.5, 64, 1.5))));
        assertFalse(RouteLanding.contains(landing(4, 4, false, EAST, new Vec3d(.5, 64, -.5))));
        assertTrue(RouteLanding.accepts(landing(2, 12, true, EAST, FEET)));
        assertTrue(RouteLanding.contains(landing(2, 12, true, null, new Vec3d(.5, 64, 10.5))));
        assertFalse(RouteLanding.contains(landing(2, 12, true, null, new Vec3d(.5, 64, 13))));
        var anchor = new RouteAnchor(new Vec3d(5, 64, .5), 9., 2., .75);
        assertFalse(RouteLanding.nearAnchor(landing(2, 12, true, null, new Vec3d(5, 64, 3), anchor)));
        assertTrue(RouteLanding.nearAnchor(landing(2, 12, true, null, new Vec3d(5, 64, 1.5), anchor)));
    }

    private static RouteRequestParam exact(Vec3d target, boolean publicRequest) {
        return new RouteRequestParam(FEET, target, null, FEET, null, null, false, null, null, publicRequest, false,
                null, null, BODY, 1.8, null, ARRIVAL);
    }

    private static RouteRequestParam goal(double radius, double travel, boolean reference, Vec3d direction,
            RouteAnchor anchor, double forward) {
        return new RouteRequestParam(FEET, null, FEET, FEET, direction, radius, reference, anchor, forward, true,
                false, null, null, BODY, 1.8, travel, ARRIVAL);
    }

    private static RouteLandingParam landing(double radius, double travel, boolean reference, Vec3d direction,
            Vec3d point) {
        return landing(radius, travel, reference, direction, point, null);
    }

    private static RouteLandingParam landing(double radius, double travel, boolean reference, Vec3d direction,
            Vec3d point, RouteAnchor anchor) {
        return new RouteLandingParam(FEET, direction, radius, travel, reference, anchor, FEET, point, ARRIVAL);
    }
}
