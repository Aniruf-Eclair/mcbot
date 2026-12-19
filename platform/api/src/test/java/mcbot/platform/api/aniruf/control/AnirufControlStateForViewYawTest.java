package mcbot.platform.api.aniruf.control;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

/** Sprint gating after projecting world-relative movement into local travel axes. */
public class AnirufControlStateForViewYawTest {

    private static AnirufControlState resolveSprintWorld(float viewYaw, double moveHeading) {
        var state = AnirufControlResolver.resolve(0L, List.of(
                AnirufControlOffers.worldMove("test", 1, moveHeading, 1.0, true, false)));
        return state.forViewYaw(viewYaw);
    }

    @Test
    public void forwardAligned_enablesSprint() {
        var axes = resolveSprintWorld(0f, 0.0);
        assertTrue(axes.sprint());
        assertEquals(1.0, axes.forward(), 1.0e-9);
        assertEquals(0.0, axes.strafe(), 1.0e-9);
    }

    @Test
    public void diagonalBelowForwardThreshold_blocksSprint() {
        var axes = resolveSprintWorld(0f, 45.0);
        assertFalse(axes.sprint());
        assertEquals(Math.cos(Math.toRadians(45)), axes.forward(), 1.0e-9);
    }

    @Test
    public void pureStrafe_blocksSprint() {
        var axes = resolveSprintWorld(0f, 90.0);
        assertFalse(axes.sprint());
        assertEquals(0.0, axes.forward(), 1.0e-9);
        assertEquals(-1.0, axes.strafe(), 1.0e-9);
    }

    @Test
    public void backward_blocksSprint() {
        var axes = resolveSprintWorld(0f, 180.0);
        assertFalse(axes.sprint());
        assertEquals(-1.0, axes.forward(), 1.0e-9);
    }

    @Test
    public void sneakIntent_blocksSprintEvenWhenForwardAligned() {
        var state = AnirufControlResolver.resolve(0L, List.of(
                AnirufControlOffers.worldMove("test", 1, 0.0, 1.0, true, true)));
        var axes = state.forViewYaw(0f);
        assertTrue(axes.sneak());
        assertFalse(axes.sprint());
    }

    @Test
    public void largeYawError_blocksSprint() {
        var axes = resolveSprintWorld(90f, 0.0);
        assertFalse(axes.sprint());
        assertEquals(0.0, axes.forward(), 1.0e-9);
        assertEquals(1.0, axes.strafe(), 1.0e-9);
    }

    @Test
    public void nonFiniteViewYaw_clearsSprint() {
        var state = AnirufControlResolver.resolve(0L, List.of(
                AnirufControlOffers.worldMove("test", 1, 0.0, 1.0, true, false)));
        var axes = state.forViewYaw(Float.NaN);
        assertFalse(axes.sprint());
    }

    @Test
    public void worldWalk_keepsSlowWalkSemantics() {
        var state = AnirufControlResolver.resolve(0L, List.of(AnirufControlOffers.worldWalk("walk", 1, 0.0, 1.0)));
        var axes = state.forViewYaw(0f);
        assertFalse(axes.sprint());
        assertFalse(axes.sneak());
        assertEquals(1.0, axes.forward(), 1.0e-9);
    }
}