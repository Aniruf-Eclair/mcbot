package mcbot.common.spatial;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import lombok.experimental.Accessors;

/** Axis-aligned box for hook threat geometry without Minecraft types. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class Box3d {
    double minX;
    double minY;
    double minZ;
    double maxX;
    double maxY;
    double maxZ;

    public Box3d inflate(double x, double y, double z) {
        return new Box3d(minX - x, minY - y, minZ - z, maxX + x, maxY + y, maxZ + z);
    }
}