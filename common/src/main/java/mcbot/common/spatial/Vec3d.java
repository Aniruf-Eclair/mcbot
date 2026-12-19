package mcbot.common.spatial;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import lombok.experimental.Accessors;

/** Minecraft-free 3D vector for spatial geometry and forecasts. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class Vec3d {
    public static final Vec3d ZERO = new Vec3d(0, 0, 0);

    double x;
    double y;
    double z;

    public static Vec3d of(double x, double y, double z) {
        return new Vec3d(x, y, z);
    }

    public Vec3d subtract(Vec3d other) {
        return new Vec3d(x - other.x, y - other.y, z - other.z);
    }

    public double lengthSquared() {
        return x * x + y * y + z * z;
    }

    public double length() {
        return Math.sqrt(lengthSquared());
    }

    public Vec3d add(Vec3d other) {
        return new Vec3d(x + other.x, y + other.y, z + other.z);
    }

    public Vec3d scale(double factor) {
        return new Vec3d(x * factor, y * factor, z * factor);
    }

    public double dot(Vec3d other) {
        return x * other.x + y * other.y + z * other.z;
    }

    public double distanceTo(Vec3d other) {
        return subtract(other).length();
    }

    public double distanceToSqr(Vec3d other) {
        return subtract(other).lengthSquared();
    }

    public Vec3d normalize() {
        double length = length();
        return length < 1.0e-12 ? ZERO : scale(1 / length);
    }

    public double horizontalDistanceSquared() {
        return x * x + z * z;
    }

    public Vec3d horizontal() {
        return new Vec3d(x, 0, z);
    }

    public Vec3d multiply(double scaleX, double scaleY, double scaleZ) {
        return new Vec3d(x * scaleX, y * scaleY, z * scaleZ);
    }
}