package mcbot.platform.api.entity.vision;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Loader-neutral FOV checks in observer yaw/pitch space. */
public final class VisionCone {
    private VisionCone() {}

    /**
     * @param halfHorizontalDeg {@code null} → always pass horizontal test
     * @param halfVerticalDeg {@code null} → always pass vertical test
     */
    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public static boolean withinFov(
            float yawDeg,
            float pitchDeg,
            @InfoParam(ParamTag.POSITION) double eyeX,
            @InfoParam(ParamTag.POSITION) double eyeY,
            @InfoParam(ParamTag.POSITION) double eyeZ,
            @InfoParam(ParamTag.POSITION) double targetX,
            @InfoParam(ParamTag.POSITION) double targetY,
            @InfoParam(ParamTag.POSITION) double targetZ,
            Float halfHorizontalDeg,
            Float halfVerticalDeg) {
        double dx = targetX - eyeX;
        double dy = targetY - eyeY;
        double dz = targetZ - eyeZ;
        double horiz = Math.hypot(dx, dz);
        if (horiz < 1.0e-6 && Math.abs(dy) < 1.0e-6) {
            return true;
        }
        float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float targetPitch = (float) Math.toDegrees(-Math.atan2(dy, horiz));
        if (halfHorizontalDeg != null
                && angleDistanceDeg(yawDeg, targetYaw) > halfHorizontalDeg + 1.0e-3f) {
            return false;
        }
        if (halfVerticalDeg != null
                && Math.abs(wrapDegrees(targetPitch - pitchDeg)) > halfVerticalDeg + 1.0e-3f) {
            return false;
        }
        return true;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private static float angleDistanceDeg(float a, float b) {
        return Math.abs(wrapDegrees(b - a));
    }

    private static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360.0f;
        if (wrapped >= 180.0f) wrapped -= 360.0f;
        if (wrapped < -180.0f) wrapped += 360.0f;
        return wrapped;
    }
}