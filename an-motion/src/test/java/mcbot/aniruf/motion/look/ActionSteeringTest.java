package mcbot.aniruf.motion.look;

import mcbot.aniruf.motion.steer.RouteSteering;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ActionSteeringTest {
    private static final float YAW_TARGET = 90;
    private static final float PITCH_TARGET = 45;
    private static final float LIMIT = 24;
    private static final float TOLERANCE = 0.00001f;

    @Test
    public void separateAdjustmentsShareOneFrameAndContinueAcrossSteps() {
        var sequencer = new MotionStepSequencer();
        var continuous = new LookTurn(LIMIT, LIMIT);
        var reference = new LookTurn(LIMIT, LIMIT);
        var entity = new Object();
        var yaw = new float[1];
        var pitch = new float[1];
        int[] entityAges = {100, 108, 116, 124};
        for (int entityAge : entityAges) {
            MotionStepFrame frame = sequencer.next();
            continuous.beginIncrementalStep(entity, entityAge, frame);
            assertEquals(
                    reference.advanceYaw(yaw[0], YAW_TARGET, LIMIT),
                    yaw[0] = continuous.advanceYaw(yaw[0], YAW_TARGET, LIMIT),
                    TOLERANCE);
            continuous.beginIncrementalStep(entity, entityAge, frame);
            assertEquals(
                    reference.advancePitch(pitch[0], PITCH_TARGET, LIMIT),
                    pitch[0] = continuous.advancePitch(pitch[0], PITCH_TARGET, LIMIT),
                    TOLERANCE);
        }
    }

    @Test
    public void skippedFramesAndAnEntityReplacementRestartTheProfile() {
        var sequencer = new MotionStepSequencer();
        var turn = new LookTurn(LIMIT, LIMIT);
        var entity = new Object();
        float initialYaw = yawStep(sequencer, turn, entity, 5, 0);
        sequencer.skip();

        float restarted = yawStep(sequencer, turn, entity, 6, initialYaw);
        assertEquals(firstYawStep(initialYaw), restarted, TOLERANCE);
        float replacement = yawStep(sequencer, turn, new Object(), 6, restarted);
        assertEquals(firstYawStep(restarted), replacement, TOLERANCE);
    }

    @Test
    public void frameFreeAdjustmentsRetainEntityAgeContinuity() {
        var turn = new LookTurn(LIMIT, LIMIT);
        var reference = new LookTurn(LIMIT, LIMIT);
        var entity = new Object();
        turn.beginIncrementalStep(entity, 7, null);
        float yaw = turn.advanceYaw(0, YAW_TARGET, LIMIT);
        assertEquals(reference.advanceYaw(0, YAW_TARGET, LIMIT), yaw, TOLERANCE);

        turn.beginIncrementalStep(entity, 8, null);
        float continued = turn.advanceYaw(yaw, YAW_TARGET, LIMIT);
        assertEquals(reference.advanceYaw(yaw, YAW_TARGET, LIMIT), continued, TOLERANCE);
        turn.beginIncrementalStep(entity, 10, null);
        assertEquals(firstYawStep(continued), turn.advanceYaw(continued, YAW_TARGET, LIMIT), TOLERANCE);
    }

    @Test
    public void sharedUphillGlanceUsesElapsedFramesEvenWhenTheRouteSkipsAFrame() {
        var sequencer = new MotionStepSequencer();
        var uphill = new RouteSteering.UphillLook();

        assertEquals(2, uphillPitch(sequencer, uphill), TOLERANCE);
        sequencer.skip();
        assertEquals(0.4375f, uphillPitch(sequencer, uphill), TOLERANCE);

        for (int i = 4; i < 9; i++) {
            sequencer.skip();
        }
        assertEquals(-8, uphillPitch(sequencer, uphill), TOLERANCE);

        for (int i = 10; i < 21; i++) {
            sequencer.skip();
        }
        assertEquals(6, uphillPitch(sequencer, uphill), TOLERANCE);
    }

    private static float yawStep(MotionStepSequencer sequencer, LookTurn turn, Object entity, int entityAge, float current) {
        MotionStepFrame frame = sequencer.next();
        turn.beginIncrementalStep(entity, entityAge, frame);
        return turn.advanceYaw(current, YAW_TARGET, LIMIT);
    }

    private static float firstYawStep(float current) {
        return new LookTurn(LIMIT, LIMIT).advanceYaw(current, YAW_TARGET, LIMIT);
    }

    private static float uphillPitch(MotionStepSequencer sequencer, RouteSteering.UphillLook uphill) {
        MotionStepFrame frame = sequencer.next();
        float pitch = uphill.pitch(frame.sequence(), 0, 2, true);
        assertEquals(pitch, uphill.pitch(frame.sequence(), 0, 2, true), TOLERANCE);
        return pitch;
    }

    /** Test-only monotonic {@link MotionStepFrame} supplier (replaces legacy entity action tick harness). */
    private static final class MotionStepSequencer {
        private long sequence;

        MotionStepFrame next() {
            return new MotionStepFrame(++sequence);
        }

        void skip() {
            sequence++;
        }
    }
}