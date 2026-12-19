package mcbot.aniruf.motion.look;

import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

/** Loader-neutral yaw/pitch helpers for session pulse enrichment and look shaping. */
public final class MotionMovementBearings {

    private MotionMovementBearings() {}

    /**
     * World-space horizontal heading (degrees) for resolved forward/strafe relative to {@code headYawDeg}.
     * Matches vanilla travel decomposition used by the movement bridge.
     */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public static float movementHeadingDeg(float headYawDeg,
            @InfoParam(ParamTag.DIRECTION) double forward,
            @InfoParam(ParamTag.DIRECTION) double strafe) {
        float yawRad = (float) Math.toRadians(headYawDeg);
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);
        double moveX = -sin * forward + cos * strafe;
        double moveZ = cos * forward + sin * strafe;
        double horiz = Math.hypot(moveX, moveZ);
        if (horiz < 1.0e-6) {
            return headYawDeg;
        }
        return (float) Math.toDegrees(Math.atan2(-moveX, moveZ));
    }

    /** Horizontal and vertical look angles (degrees) from eye position toward a world point. */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public static float[] yawPitchToward(
            @InfoParam(ParamTag.POSITION)
            double eyeX,
                    @InfoParam(ParamTag.POSITION) double eyeY,
                    @InfoParam(ParamTag.POSITION) double eyeZ,
                    @InfoParam(ParamTag.POSITION) double targetX,
                    @InfoParam(ParamTag.POSITION) double targetY,
                    @InfoParam(ParamTag.POSITION) double targetZ) {
        double dx = targetX - eyeX;
        double dy = targetY - eyeY;
        double dz = targetZ - eyeZ;
        double horiz = Math.hypot(dx, dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, horiz));
        return new float[] {yaw, pitch};
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public static float[] yawPitchTowardBlockCenter(
            @InfoParam(ParamTag.POSITION) double eyeX,
                    @InfoParam(ParamTag.POSITION) double eyeY,
                    @InfoParam(ParamTag.POSITION) double eyeZ,
                    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) BlockRef block) {
        Coords cell = block.block();
        return yawPitchToward(eyeX, eyeY, eyeZ, cell.x() + 0.5, cell.y() + 0.5, cell.z() + 0.5);
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public static boolean hasMovementIntent(@InfoParam(ParamTag.DIRECTION) double forward,
            @InfoParam(ParamTag.DIRECTION) double strafe) {
        return Math.abs(forward) > 1.0e-6 || Math.abs(strafe) > 1.0e-6;
    }

    /** Minecraft yaw degrees for a horizontal world delta (zero along +Z, +90 along -X). */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public static double worldHeadingDeg(
            @InfoParam({ParamTag.DELTA, ParamTag.POSITION}) double deltaX,
            @InfoParam({ParamTag.DELTA, ParamTag.POSITION}) double deltaZ) {
        return Math.toDegrees(Math.atan2(-deltaX, deltaZ));
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public static double worldHeadingDeg(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) double fromX,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) double fromZ,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) double toX,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) double toZ) {
        return worldHeadingDeg(toX - fromX, toZ - fromZ);
    }

    /** World-space horizontal X component for {@code magnitude} along {@code headingDeg}. */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public static double worldHorizontalX(
            @InfoParam(ParamTag.ORIENTATION) double headingDeg,
            @InfoParam({ParamTag.DIRECTION, ParamTag.QUANTITY}) double magnitude) {
        return -Math.sin(Math.toRadians(headingDeg)) * magnitude;
    }

    /** World-space horizontal Z component for {@code magnitude} along {@code headingDeg}. */
    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    public static double worldHorizontalZ(
            @InfoParam(ParamTag.ORIENTATION) double headingDeg,
            @InfoParam({ParamTag.DIRECTION, ParamTag.QUANTITY}) double magnitude) {
        return Math.cos(Math.toRadians(headingDeg)) * magnitude;
    }
}