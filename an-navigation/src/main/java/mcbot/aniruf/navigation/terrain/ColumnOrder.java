package mcbot.aniruf.navigation.terrain;

import static mcbot.aniruf.navigation.constant.NavigationLimits.ROUTE_MARGIN;

import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;

/** Permutation of the original square: swept body with halo, local rectangle, then the rest. */
final class ColumnOrder {
    final int[] indices;
    final int directEnd;
    final int localEnd;

    ColumnOrder(
            @InfoParam({ParamTag.CONSTRAINT, ParamTag.POSITION}) Coords min,
            @InfoParam(ParamTag.DIRECTION) int side,
            @InfoParam(ParamTag.SUBJECT) Box3d body,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d start,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target) {
        indices = new int[side * side];
        // Share small squares with area queries unless a single graph edge can finish inline.
        if (target == null || (side < 2 * ROUTE_MARGIN && !adjacent(start, target))
                || target.x() < min.x() + 1 || target.x() >= min.x() + side - 1
                || target.z() < min.z() + 1 || target.z() >= min.z() + side - 1) {
            directEnd = localEnd = 0;
            for (int i = 0; i < indices.length; i++) indices[i] = i;
            return;
        }
        int left = Math.max(min.x(), (int) Math.floor(Math.min(start.x(), target.x())) - ROUTE_MARGIN);
        int right = Math.min(min.x() + side - 1, (int) Math.floor(Math.max(start.x(), target.x())) + ROUTE_MARGIN);
        int near = Math.max(min.z(), (int) Math.floor(Math.min(start.z(), target.z())) - ROUTE_MARGIN);
        int far = Math.min(min.z() + side - 1, (int) Math.floor(Math.max(start.z(), target.z())) + ROUTE_MARGIN);
        localEnd = (right - left + 1) * (far - near + 1);
        int direct = 0, local = localEnd, rest = localEnd;
        double dx = target.x() - start.x(), dz = target.z() - start.z();
        // Project the segment against a cell expanded by the body half-extents and one
        // neighbour. The two grid axes and the segment normal cover diagonal corners too.
        double rx = 1.5 + (body.maxX() - body.minX()) / 2;
        double rz = 1.5 + (body.maxZ() - body.minZ()) / 2;
        for (int i = 0; i < indices.length; i++) {
            int x = min.x() + i % side, z = min.z() + i / side;
            if (x < left || x > right || z < near || z > far) {
                indices[rest++] = i;
            } else {
                double a = x + .5 - start.x(), b = z + .5 - start.z();
                if (Math.abs(a - dx / 2) <= rx + Math.abs(dx) / 2
                        && Math.abs(b - dz / 2) <= rz + Math.abs(dz) / 2
                        && Math.abs(a * dz - b * dx) <= rx * Math.abs(dz) + rz * Math.abs(dx)) {
                    indices[direct++] = i;
                } else {
                    indices[--local] = i;
                }
            }
        }
        directEnd = direct;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private static boolean adjacent(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d start,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target) {
        return Math.abs(Math.floor(start.x()) - Math.floor(target.x())) <= 1
                && Math.abs(Math.floor(start.z()) - Math.floor(target.z())) <= 1;
    }
}
