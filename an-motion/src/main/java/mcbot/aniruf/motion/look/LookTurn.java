package mcbot.aniruf.motion.look;

import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Advances a view by one tick, with separate speed limits for yaw and pitch. All angles are in degrees. */
public final class LookTurn {
    private static final double ANGLE_TOLERANCE = 0.1;
    private static final float TICKS_PER_SECOND = 20f;
    @InfoParam(ParamTag.ORIENTATION)
    private final Axis yaw = new Axis();
    @InfoParam(ParamTag.ORIENTATION)
    private final Axis pitch = new Axis();
    @InfoParam(ParamTag.CONSTRAINT)
    private final float yawLimit;
    @InfoParam(ParamTag.CONSTRAINT)
    private final float pitchLimit;
    private Object stepEntity;
    private int lastEntityAge;
    @InfoParam(ParamTag.EVIDENCE)
    private MotionStepFrame lastFrame;

    public LookTurn(@InfoParam(ParamTag.CONSTRAINT) float yawLimit, @InfoParam(ParamTag.CONSTRAINT) float pitchLimit) {
        this.yawLimit = yawLimit;
        this.pitchLimit = pitchLimit;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public void reset() {
        yaw.reset();
        pitch.reset();
    }

    /** Starts an incremental adjustment. Separate yaw and pitch steps may share the same frame. */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public void beginIncrementalStep(@InfoParam(ParamTag.SUBJECT) Object entity, int entityAge,
            @InfoParam(ParamTag.CURRENT) MotionStepFrame frame) {
        boolean gap = frame != null && lastFrame != null
                ? frame.sequence() - lastFrame.sequence() > 1
                : entityAge - lastEntityAge > 1;
        if (gap || stepEntity != null && stepEntity != entity) reset();
        stepEntity = entity;
        lastEntityAge = entityAge;
        lastFrame = frame;
    }

    /** Releases the previous entity and its interpolation state at the end of its lifetime. */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public void clearIncrementalHistory() {
        stepEntity = null;
        lastEntityAge = 0;
        lastFrame = null;
        reset();
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.PROGRESS})
    public Step advance(
            @InfoParam(ParamTag.ORIENTATION) float currentYaw,
            @InfoParam(ParamTag.ORIENTATION) float currentPitch,
            @InfoParam(ParamTag.ORIENTATION) float targetYaw,
            @InfoParam(ParamTag.ORIENTATION) float targetPitch) {
        return advanceSeconds(currentYaw, currentPitch, targetYaw, targetPitch, 1f / TICKS_PER_SECOND);
    }

    /**
     * Frame-rate advance. {@code deltaSeconds} is wall time so first-person view can fill sub-tick poses.
     * Per-tick yaw/pitch caps scale with {@code deltaSeconds * 20}.
     */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.PROGRESS})
    public Step advanceSeconds(
            @InfoParam(ParamTag.ORIENTATION)
            float currentYaw,
                    @InfoParam(ParamTag.ORIENTATION) float currentPitch,
                    @InfoParam(ParamTag.ORIENTATION) float targetYaw,
                    @InfoParam(ParamTag.ORIENTATION) float targetPitch, float deltaSeconds) {
        float tickDelta = Math.max(0f, deltaSeconds * TICKS_PER_SECOND);
        float yawCap = yawLimit * Math.max(tickDelta, 1e-4f);
        float pitchCap = pitchLimit * Math.max(tickDelta, 1e-4f);
        float nearestYaw = nearestYaw(currentYaw, targetYaw);
        float nextYaw = yaw.advance(currentYaw, nearestYaw, yawCap, tickDelta);
        float nextPitch = pitch.advance(
                currentPitch,
                targetPitch == 0 ? 0 : (float) clamp(targetPitch, -90, 90),
                pitchCap,
                tickDelta);
        return new Step(
                nextYaw,
                nextPitch,
                nextYaw == nearestYaw && nextPitch == (float) clamp(targetPitch, -90, 90));
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.PROGRESS})
    public float advanceYaw(@InfoParam(ParamTag.CURRENT) float current,
            @InfoParam(ParamTag.TARGET) float target, @InfoParam(ParamTag.CONSTRAINT) float limit) {
        return yaw.advance(current, nearestYaw(current, target), limit, 1.0);
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.PROGRESS})
    public float advancePitch(@InfoParam(ParamTag.CURRENT) float current,
            @InfoParam(ParamTag.TARGET) float target, @InfoParam(ParamTag.CONSTRAINT) float limit) {
        return pitch.advance(current, target == 0 ? 0 : (float) clamp(target, -90, 90), limit, 1.0);
    }

    @Value
    @Accessors(fluent = true)
    public static final class Step {
        @InfoParam(ParamTag.ORIENTATION)
        float yaw;
        @InfoParam(ParamTag.ORIENTATION)
        float pitch;
        boolean settled;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    private static float nearestYaw(@InfoParam(ParamTag.CURRENT) float current,
            @InfoParam(ParamTag.TARGET) float target) {
        double delta = (double) target - current;
        return (float) (target + (wrapDegrees(delta) - delta));
    }

    private static double wrapDegrees(double angle) {
        double wrapped = angle % 360;
        if (wrapped >= 180) wrapped -= 360;
        if (wrapped < -180) wrapped += 360;
        return wrapped;
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    private static final class Axis {
        @InfoParam(ParamTag.EVIDENCE)
        private double[] samples;
        private float start, last;
        @InfoParam(ParamTag.DIRECTION)
        private double direction;
        @InfoParam(ParamTag.STATUS)
        private double phase;

        @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
        private void reset() {
            samples = null;
        }

        @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.PROGRESS})
        private float advance(@InfoParam(ParamTag.CURRENT) float current,
                @InfoParam(ParamTag.TARGET) float target,
                @InfoParam(ParamTag.CONSTRAINT) float limit, double tickDelta) {
            double delta = (double) target - current;
            if (Math.abs(delta) <= Math.min(ANGLE_TOLERANCE, limit)) {
                reset();
                return target;
            }
            double heading = Math.signum(delta);
            if (samples == null || current != last || heading != direction) {
                samples = TurnProfile.samples(Math.abs(delta));
                start = current;
                direction = heading;
                phase = 0;
            }
            phase = Math.min(phase + tickDelta, samples.length - 1);
            double progress = sampleAt(samples, phase);
            // Keep the current phase when a tracked target shifts along the turn.
            double desired = start + (target - (double) start) * progress;
            double travel = clamp((desired - current) * direction, 0, Math.min(Math.abs(delta), limit));
            last = (float) (current + direction * travel);
            if (last == target) reset();
            return last;
        }

        @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.OBSERVATION})
        private static double sampleAt(@InfoParam(ParamTag.EVIDENCE) double[] samples,
                @InfoParam(ParamTag.STATUS) double phase) {
            int i = (int) phase;
            if (i >= samples.length - 1) {
                return samples[samples.length - 1];
            }
            double fraction = phase - i;
            return samples[i] + (samples[i + 1] - samples[i]) * fraction;
        }
    }
}