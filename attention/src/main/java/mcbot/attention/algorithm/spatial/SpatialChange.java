package mcbot.attention.algorithm.spatial;

import mcbot.common.spatial.Vec3d;

/** World-space differences. No coordinates are rounded during comparison. */
public final class SpatialChange {
    private SpatialChange() {}

    /** Shortest signed turn in [-180, 180). Pitch uses ordinary subtraction. */
    public static double yawDelta(double current, double previous) {
        double turn = (current % 360 - previous % 360) % 360;
        if (turn >= 180) return turn - 360;
        if (turn < -180) return turn + 360;
        return turn;
    }

    public static boolean finite(Vec3d value) {
        return Double.isFinite(value.x()) && Double.isFinite(value.y()) && Double.isFinite(value.z());
    }

    public static double magnitude(Vec3d delta) {
        return Math.hypot(Math.hypot(delta.x(), delta.y()), delta.z());
    }
}
