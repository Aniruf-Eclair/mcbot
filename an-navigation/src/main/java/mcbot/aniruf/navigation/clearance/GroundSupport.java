package mcbot.aniruf.navigation.clearance;

import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;

/** Top faces at feet height. Body overlap suffices for physical contact, walking needs the centre. */
public final class GroundSupport {
    private GroundSupport() {}

    /** A single full block below the planned feet, checked against sampled or live collision shapes. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static boolean fullBlock(@InfoParam(ParamTag.AREA) List<Box3d> shapes,
            @InfoParam(ParamTag.POSITION) Vec3d feet) {
        for (var box : shapes) {
            if (box.maxY() == feet.y() && box.minY() <= feet.y() - 1
                    && box.minX() <= feet.x() - .5 && box.maxX() >= feet.x() + .5
                    && box.minZ() <= feet.z() - .5 && box.maxZ() >= feet.z() + .5) return true;
        }
        return false;
    }

    /** As for block coordinates, the minimum side owns the seam. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    static boolean contains(@InfoParam(ParamTag.AREA) Box3d face,
            @InfoParam(ParamTag.POSITION) double x, @InfoParam(ParamTag.POSITION) double z) {
        return face.minX() <= x && x < face.maxX() && face.minZ() <= z && z < face.maxZ();
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static boolean covers(@InfoParam(ParamTag.AREA) List<Box3d> faces,
            @InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to) {
        if (from.equals(to)) {
            for (var face : faces) {
                if (contains(face, from.x(), from.z())) return true;
            }
            return false;
        }
        return firstGap(faces, from, to) == null;
    }

    /** Same continuous centre test as planning, over live support faces at the current feet height. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static Vec3d firstGap(@InfoParam(ParamTag.AREA) List<Box3d> faces,
            @InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to) {
        var segment = new HorizontalSegment();
        segment.reset(from, to);
        for (var face : faces) segment.support(face);
        return segment.firstGap();
    }
}
