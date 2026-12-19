package mcbot.forge.aniruf.embodiment;

import static org.junit.Assert.*;

import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public class ForgeAnirufChunkTrackingTest {
    private final ForgeAnirufChunkTracking tracking = new ForgeAnirufChunkTracking();

    @Test public void stationaryBodyRefreshesTenTimesInTwoHundredTicks() {
        int moves = 0;
        for (int tick = 0; tick < 200; tick++) {
            boolean update = tracking.advance(tick, new Vec3(8, 64, 2), false);
            assertEquals(tick % 20 == 0, update);
            if (update) moves++;
        }
        assertEquals(10, moves);
    }

    @Test public void subBlockMovementAndTeleportUseLastTrackedPositionAndRestartTheIdleClock() {
        Vec3 spawn = new Vec3(-1, 64, 2);
        assertTrue(tracking.advance(10, spawn, false));
        assertTrue(tracking.advance(11, spawn.add(.01, 0, 0), false));
        assertTrue(tracking.advance(12, spawn.add(.01, -.01, 0), false));
        Vec3 destination = new Vec3(1000, 63, -42);
        assertTrue(tracking.advance(13, destination, false));
        assertFalse(tracking.advance(32, destination, false));
        assertTrue(tracking.advance(33, destination, false));
    }

    @Test public void identityOrTrackingModeChangesBypassIdleDelayEvenAcrossTickOverflow() {
        assertTrue(tracking.advance(Integer.MAX_VALUE - 1, Vec3.ZERO, false));
        assertTrue(tracking.advance(Integer.MAX_VALUE, Vec3.ZERO, true));
        assertFalse(tracking.advance(Integer.MIN_VALUE, Vec3.ZERO, false));
        assertTrue(tracking.advance(Integer.MIN_VALUE + 19, Vec3.ZERO, false));
    }
}
