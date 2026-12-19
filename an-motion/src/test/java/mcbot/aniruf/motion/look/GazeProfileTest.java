package mcbot.aniruf.motion.look;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Caps and one-tick steps should feel graded: idle soft, social medium, combat unchanged and never a snap. */
public class GazeProfileTest {
    private static final float YAW_TARGET = 90f;
    private static final float PITCH_TARGET = 20f;
    private static final float TOLERANCE = 0.001f;

    @Test
    public void limitsStayBelowTheOldIdleSnapAndKeepCombatSteps() {
        assertTrue(GazeProfile.SOFT.yawLimit() < 10f);
        assertTrue(GazeProfile.SOFT.pitchLimit() < 4f);
        assertTrue(GazeProfile.SOCIAL.yawLimit() >= 10f && GazeProfile.SOCIAL.yawLimit() <= 12f);
        assertTrue(GazeProfile.SOCIAL.pitchLimit() < GazeProfile.SOCIAL.yawLimit());
        assertTrue(GazeProfile.SOCIAL.pitchLimit() < GazeProfile.COMBAT.pitchLimit());
        assertTrue(GazeProfile.COMBAT.yawLimit() == 24f);
        assertTrue(GazeProfile.COMBAT.pitchLimit() == 16f);
        assertTrue(GazeProfile.SOFT.yawLimit() < GazeProfile.SOCIAL.yawLimit());
        assertTrue(GazeProfile.SOCIAL.yawLimit() < GazeProfile.COMBAT.yawLimit());
    }

    @Test
    public void aLargeTurnEasesAcrossTicksAndNeverSnaps() {
        // 150° stays on one side of the yaw wrap and is large enough for the softer caps to bind.
        int soft = ticksToYaw(GazeProfile.SOFT, 150f);
        int social = ticksToYaw(GazeProfile.SOCIAL, 150f);
        int combat = ticksToYaw(GazeProfile.COMBAT, 150f);
        assertTrue("soft=" + soft + " social=" + social, soft > social);
        assertTrue("social=" + social + " combat=" + combat, social > combat);
        assertTrue(combat > 1);
        for (var profile : GazeProfile.values()) {
            var first = profile.lookTurn().advance(0f, 0f, YAW_TARGET, PITCH_TARGET);
            assertFalse(profile + " settled a " + YAW_TARGET + "° glance in one tick", first.settled());
            assertTrue(Math.abs(first.yaw()) <= profile.yawLimit() + TOLERANCE);
            assertTrue(Math.abs(first.pitch()) <= profile.pitchLimit() + TOLERANCE);
            assertTrue(first.yaw() > 0f && first.yaw() < YAW_TARGET);
            assertTrue(first.pitch() > 0f && first.pitch() < PITCH_TARGET);
        }
    }

    private static int ticksToYaw(GazeProfile profile, float targetYaw) {
        var turn = profile.lookTurn();
        float yaw = 0f;
        int ticks = 0;
        while (Math.abs(targetYaw - yaw) > 0.2f) {
            float next = turn.advance(yaw, 0f, targetYaw, 0f).yaw();
            float step = Math.abs(next - yaw);
            assertTrue(step > 0f);
            assertTrue(step <= profile.yawLimit() + TOLERANCE);
            assertTrue(next > yaw && next <= targetYaw);
            yaw = next;
            if (++ticks > 80) throw new AssertionError(profile + " did not reach " + targetYaw);
        }
        return ticks;
    }
}