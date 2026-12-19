package mcbot.aniruf.motion.steer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import mcbot.aniruf.motion.steer.constant.RouteSteerLimits;
import org.junit.Test;

public class RouteSteeringGaitTest {

    @Test
    public void groundBrakeDistance_differsByGait() {
        assertEquals(RouteSteerLimits.WALK_GROUND_BRAKE_DISTANCE, RouteSteering.groundBrakeDistance(false), 1.0e-9);
        assertEquals(RouteSteerLimits.SPRINT_GROUND_BRAKE_DISTANCE, RouteSteering.groundBrakeDistance(true), 1.0e-9);
    }

    @Test
    public void canEnableSprint_requiresAllInputs() {
        assertTrue(RouteSteering.canEnableSprint(true, true, true, 2f, 8f));
        assertFalse(RouteSteering.canEnableSprint(false, true, true, 2f, 8f));
        assertFalse(RouteSteering.canEnableSprint(true, false, true, 2f, 8f));
        assertFalse(RouteSteering.canEnableSprint(true, true, false, 2f, 8f));
        assertFalse(RouteSteering.canEnableSprint(true, true, true, 12f, 8f));
    }
}