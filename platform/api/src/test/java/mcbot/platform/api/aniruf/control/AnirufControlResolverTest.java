package mcbot.platform.api.aniruf.control;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.List;
import mcbot.platform.api.aniruf.control.domain.AnirufControlOfferParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import org.junit.Test;

public class AnirufControlResolverTest {

    @Test
    public void emptyOffers_neutral() {
        AnirufControlState state = AnirufControlResolver.resolve(10L, List.of());
        assertTrue(state.neutral());
        assertEquals(0.0, state.forward(), 0.0);
    }

    @Test
    public void higherPriorityWins() {
        AnirufLocomotionParam low = locomotion(0.5, 0.0);
        AnirufLocomotionParam high = locomotion(1.0, 0.0);
        AnirufControlOfferParam a = AnirufControlOffers.of("a", 5, low);
        AnirufControlOfferParam b = AnirufControlOffers.of("b", 10, high);
        AnirufControlState state = AnirufControlResolver.resolve(1L, List.of(a, b));
        assertEquals(1.0, state.forward(), 0.0);
        assertEquals("b", state.winningSourceId());
    }

    @Test
    public void expiredOfferSkipped() {
        AnirufControlOfferParam expired = AnirufControlOffers.of("old", 100, locomotion(1.0, 0.0));
        expired.setExpiresAtWorldTime(5L);
        AnirufControlState state = AnirufControlResolver.resolve(6L, List.of(expired));
        assertTrue(state.neutral());
    }

    @Test
    public void worldWalkProjectsStrafeAndBackwardRelativeToTravelYaw() {
        var strafe = AnirufControlResolver.resolve(1L, List.of(AnirufControlOffers.worldWalk("walk", 1, -90.0, 1.0)));
        assertTrue(strafe.keepsView());
        assertEquals(0.0, strafe.forViewYaw(0f).forward(), 1.0e-9);
        assertEquals(1.0, strafe.forViewYaw(0f).strafe(), 1.0e-9);
        assertEquals(-1.0, strafe.forViewYaw(90f).forward(), 1.0e-9);
        assertEquals(0.0, strafe.forViewYaw(90f).strafe(), 1.0e-9);

        var braking = AnirufControlResolver.resolve(1L, List.of(AnirufControlOffers.worldWalk("walk", 1, 37.0, 0.0)));
        assertFalse(braking.neutral());
        assertTrue(braking.keepsView());
        assertEquals(0.0, braking.forViewYaw(90f).forward(), 0.0);
        assertEquals(0.0, braking.forViewYaw(90f).strafe(), 0.0);
    }

    @Test
    public void worldWalkProjectsAnArbitraryHeadingWithTheRequestedMagnitude() {
        var winner = AnirufControlResolver.resolve(1L, List.of(AnirufControlOffers.worldWalk("walk", 1, 397.0, 0.4)));
        var axes = winner.forViewYaw(0f);

        assertEquals(0.4 * Math.cos(Math.toRadians(37)), axes.forward(), 1.0e-9);
        assertEquals(-0.4 * Math.sin(Math.toRadians(37)), axes.strafe(), 1.0e-9);
        assertEquals(0.4, Math.hypot(axes.forward(), axes.strafe()), 1.0e-9);
        assertEquals("walk", axes.winningSourceId());
        assertFalse(axes.sprint());
        assertFalse(axes.sneak());
    }

    @Test
    public void rejectedWorldWalkOffersDoNotOverrideLocalControl() {
        var expired = AnirufControlOffers.worldWalk("expired", 100, -90.0, 1.0);
        expired.setExpiresAtWorldTime(5L);
        var invalid = AnirufControlOffers.worldWalk("invalid", 100, Double.NaN, 1.0);
        var invalidSpeed = AnirufControlOffers.worldWalk("invalidSpeed", 100, 0.0, 1.1);
        var lowerPriority = AnirufControlOffers.worldWalk("lower", 1, 37.0, 1.0);
        var local = AnirufControlOffers.of("local", 10, locomotion(0.5, 0.3));

        var winner = AnirufControlResolver.resolve(6L, List.of(expired, invalid, invalidSpeed, local, lowerPriority));

        assertEquals("local", winner.winningSourceId());
        assertFalse(winner.keepsView());
        assertSame(winner, winner.forViewYaw(90f));
        assertEquals(0.5, winner.forward(), 0.0);
        assertEquals(0.3, winner.strafe(), 0.0);
    }

    private static AnirufLocomotionParam locomotion(double forward, double strafe) {
        AnirufLocomotionParam param = new AnirufLocomotionParam();
        param.setForward(forward);
        param.setStrafe(strafe);
        return param;
    }
}
