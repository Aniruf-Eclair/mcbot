package mcbot.aniruf.motion.steer;

import mcbot.aniruf.motion.steer.constant.RouteSteerLimits;
import mcbot.aniruf.motion.steer.domain.RouteSprintEligibilityParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Computes movement input and pitch for route steering without consulting the world. */
public final class RouteSteering {
    public static final float UPHILL_PITCH_STEP = 1.5f;
    private static final double CORNER_SLOWDOWN_DISTANCE = 1.0;
    private static final float MAX_CORNER_LOOK_LEAD = 25;
    private static final float DOWNHILL_PITCH = 30;
    private static final float SLOPE_PITCH_STEP = 6;
    private static final float WALK_PITCH_STEP = 4;

    private RouteSteering() {}

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static double groundBrakeDistance(@InfoParam(ParamTag.STATUS) boolean sprinting) {
        return sprinting ? RouteSteerLimits.SPRINT_GROUND_BRAKE_DISTANCE : RouteSteerLimits.WALK_GROUND_BRAKE_DISTANCE;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static boolean nearingCorner(@InfoParam(ParamTag.DISTANCE) double squaredDistance) {
        return nearingCorner(squaredDistance, CORNER_SLOWDOWN_DISTANCE);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static boolean nearingCorner(
            @InfoParam(ParamTag.DISTANCE) double squaredDistance,
            @InfoParam(ParamTag.DISTANCE) double brakeDistance) {
        return squaredDistance < brakeDistance * brakeDistance;
    }

    /**
     * Whether sprint gait is allowed this frame from caller-supplied body and route facts (no preference scores).
     */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    public static boolean canEnableSprint(@InfoParam(ParamTag.GOAL) RouteSprintEligibilityParam param) {
        if (param == null) {
            return false;
        }
        return canEnableSprint(param.isBodyCanSprint(), param.isClearanceClear(), param.isHeadingWithinLimit(),
                param.getYawErrorDeg(), param.getMaxYawErrorDeg());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    public static boolean canEnableSprint(
            @InfoParam(ParamTag.STATUS) boolean bodyCanSprint,
            @InfoParam(ParamTag.STATUS) boolean clearanceClear,
            @InfoParam(ParamTag.STATUS) boolean headingWithinLimit,
            @InfoParam(ParamTag.ORIENTATION) float yawErrorDeg,
            @InfoParam(ParamTag.RANGE) float maxYawErrorDeg) {
        return bodyCanSprint
                && clearanceClear
                && headingWithinLimit
                && Math.abs(yawErrorDeg) <= maxYawErrorDeg;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static float cornerLookLead(float turnAngle,
            @InfoParam(ParamTag.DISTANCE) double distance,
            @InfoParam(ParamTag.RANGE) double reachDistance) {
        double progress = (CORNER_SLOWDOWN_DISTANCE - distance) / (CORNER_SLOWDOWN_DISTANCE - reachDistance);
        progress = Math.max(0, Math.min(1, progress));
        float lead = Math.max(-MAX_CORNER_LOOK_LEAD, Math.min(MAX_CORNER_LOOK_LEAD, turnAngle * 0.25f));
        return (float) (lead * progress * progress * (3 - 2 * progress));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static float groundForward(
            float yawError,
            @InfoParam(ParamTag.STATUS) boolean sneaking,
            boolean tightAlignment,
            boolean nearingCorner,
            boolean leavingCorner,
            @InfoParam(ParamTag.DISTANCE) double cornerDistance) {
        float forward;
        if (sneaking) forward = 0.3f;
        else if (tightAlignment) forward = 1.0f;
        else forward = (float) Math.max(0.48, Math.cos(Math.toRadians(yawError)));
        if (nearingCorner) forward = Math.min(forward, (float) Math.max(0.4, cornerDistance / CORNER_SLOWDOWN_DISTANCE));
        if (leavingCorner && !tightAlignment) forward = Math.min(forward, 0.45f);
        return forward;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static float swimForward(float yawError, @InfoParam(ParamTag.STATUS) boolean sneaking) {
        return sneaking ? 0.3f : (yawError < 28 ? 1.0f : 0.65f);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static float downhillPitch(int elevationChange) {
        return elevationChange < 0 ? DOWNHILL_PITCH : 0;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.POSTURE, MethodTag.ASSESSMENT})
    public static float walkingPitchStep(int elevationChange) {
        return elevationChange == 0 ? WALK_PITCH_STEP : SLOPE_PITCH_STEP;
    }

    /** Looks along the treads, with a brief glance at the start of an uphill section. */
    public static final class UphillLook {
        private static final float TREAD_PITCH = 6;
        private static final float GLANCE_PITCH = -8;
        private static final float SECTION_TURN = 50;
        private static final int GLANCE_RISE_TICKS = 8;
        private static final int GLANCE_RETURN_TICKS = 12;
        private static final int GLANCE_SPACING_TICKS = 24;
        private static final int SECTION_GAP_TICKS = 10;

        private long lastUphillTick = -GLANCE_SPACING_TICKS;
        private long glanceTick = -GLANCE_SPACING_TICKS;
        @InfoParam(ParamTag.ORIENTATION)
        private float sectionYaw;
        private float glanceStart;

        @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
        public boolean recentlyClimbed(@InfoParam(ParamTag.TIMESTAMP) int tick) {
            return recentlyClimbed((long) tick);
        }

        @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
        public boolean recentlyClimbed(@InfoParam(ParamTag.TIMESTAMP) long tick) {
            return tick - lastUphillTick <= SECTION_GAP_TICKS;
        }

        @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
        public float pitch(
                @InfoParam(ParamTag.TIMESTAMP) int tick, float headingYaw,
                @InfoParam(ParamTag.ORIENTATION) float currentPitch, boolean rising) {
            return pitch((long) tick, headingYaw, currentPitch, rising);
        }

        @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
        public float pitch(
                @InfoParam(ParamTag.TIMESTAMP) long tick, float headingYaw,
                @InfoParam(ParamTag.ORIENTATION) float currentPitch, boolean rising) {
            boolean continuing = recentlyClimbed(tick);
            long age = tick - glanceTick;
            if (rising && age >= GLANCE_SPACING_TICKS
                    && (!continuing || Math.abs(Math.IEEEremainder(headingYaw - sectionYaw, 360)) >= SECTION_TURN)) {
                sectionYaw = headingYaw;
                glanceStart = currentPitch;
                glanceTick = tick;
                age = 0;
            }
            if (rising || continuing) lastUphillTick = tick;
            if (age < GLANCE_RISE_TICKS) return ease(glanceStart, GLANCE_PITCH, age / (float) GLANCE_RISE_TICKS);
            if (age < GLANCE_RISE_TICKS + GLANCE_RETURN_TICKS) {
                return ease(GLANCE_PITCH, TREAD_PITCH, (age - GLANCE_RISE_TICKS) / (float) GLANCE_RETURN_TICKS);
            }
            return TREAD_PITCH;
        }

        @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
        private static float ease(
                @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) float from,
                @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) float to,
                @InfoParam(ParamTag.PROGRESS) float progress) {
            return from + (to - from) * progress * progress * (3 - 2 * progress);
        }
    }
}