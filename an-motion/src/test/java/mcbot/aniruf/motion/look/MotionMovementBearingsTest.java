package mcbot.aniruf.motion.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import mcbot.common.domain.Coords;
import mcbot.platform.api.block.BlockRef;
import org.junit.Test;

public class MotionMovementBearingsTest {

    private static final float EPS = 0.05f;

    @Test
    public void movementHeadingDeg_forwardRelativeToHead() {
        assertEquals(0f, MotionMovementBearings.movementHeadingDeg(0f, 1.0, 0.0), EPS);
        assertEquals(90f, MotionMovementBearings.movementHeadingDeg(90f, 1.0, 0.0), EPS);
    }

    @Test
    public void movementHeadingDeg_strafeRightFromNorthFacingHead() {
        float heading = MotionMovementBearings.movementHeadingDeg(0f, 0.0, 1.0);
        assertEquals(-90f, heading, EPS);
    }

    @Test
    public void yawPitchTowardBlockCenter_anglesTowardBlock() {
        BlockRef block = new BlockRef("minecraft:overworld", new Coords(5, 64, 5));
        float[] angles = MotionMovementBearings.yawPitchTowardBlockCenter(0.5, 64.0, 0.5, block);
        assertEquals(-45f, angles[0], EPS);
        assertTrue(angles[1] < 0f);
    }

    @Test
    public void hasMovementIntent_nonZeroAxes() {
        assertTrue(MotionMovementBearings.hasMovementIntent(1.0, 0.0));
        assertTrue(MotionMovementBearings.hasMovementIntent(0.0, -1.0));
    }

    @Test
    public void worldHeadingAndVector_roundTripAlongPlusZ() {
        assertEquals(0.0, MotionMovementBearings.worldHeadingDeg(0.0, 1.0), EPS);
        assertEquals(0.0, MotionMovementBearings.worldHorizontalX(0.0, 1.0), EPS);
        assertEquals(1.0, MotionMovementBearings.worldHorizontalZ(0.0, 1.0), EPS);
    }
}