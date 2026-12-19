package mcbot.aniruf.perception.events.enums;

import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Absolute Minecraft bearings clockwise in yaw, starting at south (0 degrees). */
public enum WorldSector {
    SOUTH, SOUTHWEST, WEST, NORTHWEST, NORTH, NORTHEAST, EAST, SOUTHEAST, UP, DOWN, HERE;

    private static final WorldSector[] SECTORS = values();

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    public static WorldSector between(@InfoParam(value = ParamTag.ORIGIN, frame = InfoFrame.WORLD) VecCoords eye,
            @InfoParam(value = ParamTag.POSITION, frame = InfoFrame.WORLD) VecCoords point) {
        double dx = point.x() - eye.x(), dy = point.y() - eye.y(), dz = point.z() - eye.z();
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) return null;
        if (dx == 0 && dz == 0) return dy > 0 ? UP : dy < 0 ? DOWN : HERE;
        int sector = (int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 45);
        return SECTORS[Math.floorMod(sector, 8)];
    }
}
