package mcbot.platform.api.world.terrain;

import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.world.terrain.constant.TerrainLimits;

/** Non-allocating bounds checks before visiting any block or resolving an actor. */
public final class TerrainVolumes {
    private TerrainVolumes() {}

    /** Number of cells in an inclusive region, or zero for inverted or oversized ranges. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    public static int cellCount(@InfoParam({ParamTag.CONSTRAINT, ParamTag.POSITION}) Coords min,
            @InfoParam({ParamTag.CONSTRAINT, ParamTag.POSITION}) Coords max) {
        return size((double) max.x() - min.x() + 1, (double) max.y() - min.y() + 1, (double) max.z() - min.z() + 1);
    }

    /** Counts only cells with positive overlap, including the downward extent. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    public static int cellCount(@InfoParam(ParamTag.AREA) Box3d box, @InfoParam(ParamTag.RANGE) Double supportDepth) {
        if (supportDepth == null || !Double.isFinite(supportDepth) || supportDepth < 0
                || !(box.minX() < box.maxX() && box.minY() < box.maxY() && box.minZ() < box.maxZ())) {
            return 0;
        }
        return size(Math.ceil(box.maxX()) - Math.floor(box.minX()),
                Math.ceil(box.maxY()) - Math.floor(box.minY() - supportDepth),
                Math.ceil(box.maxZ()) - Math.floor(box.minZ()));
    }

    /**
     * Cells visited by a collision scan, or zero if invalid or above the terrain limit.
     * Include a one-cell halo for protruding shapes and the support row below an integral bottom.
     */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    public static int collisionScanCells(@InfoParam(ParamTag.AREA) Box3d box,
            @InfoParam(ParamTag.RANGE) Double supportDepth) {
        if (cellCount(box, supportDepth) == 0) return 0;
        return size(Math.ceil(box.maxX()) - Math.floor(box.minX()) + 2,
                Math.ceil(box.maxY()) - Math.floor(Math.nextDown(box.minY() - supportDepth)) + 2,
                Math.ceil(box.maxZ()) - Math.floor(box.minZ()) + 2);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private static int size(@InfoParam(ParamTag.POSITION) double x, @InfoParam(ParamTag.POSITION) double y,
            @InfoParam(ParamTag.POSITION) double z) {
        // Widen before subtracting and multiplying. Even a long can overflow on three int ranges.
        double cells = x * y * z;
        return x > 0 && y > 0 && z > 0 && cells <= TerrainLimits.MAX_CELLS ? (int) cells : 0;
    }
}
