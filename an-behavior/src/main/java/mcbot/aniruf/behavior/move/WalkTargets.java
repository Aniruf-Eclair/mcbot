package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.*;

import mcbot.aniruf.behavior.move.domain.MoveToParam;
import mcbot.aniruf.behavior.move.domain.WalkParam;
import mcbot.aniruf.behavior.move.enums.WalkDirection;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.posture.PostureBody;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntitySnapshot;

public final class WalkTargets {
    private WalkTargets() {}

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static boolean valid(@InfoParam(ParamTag.GOAL) MoveToParam param) {
        if (param == null) return false;
        boolean coordinate = param.getX() != null || param.getY() != null || param.getZ() != null;
        boolean reference = param.getReferenceId() != null;
        boolean directional = param.getDirection() != null && param.getDistance() != null;
        if (coordinate) {
            return finite(param.getX()) && finite(param.getY()) && finite(param.getZ())
                    && param.getExplore() == null && !reference && param.getRadius() == null
                    && param.getDirection() == null && param.getDistance() == null;
        }
        if (directional) {
            return finite(param.getDistance()) && param.getDistance() > MIN_DIRECTION_MOVE_DISTANCE
                    && param.getExplore() == null
                    && !reference && param.getRadius() == null && param.getX() == null && param.getY() == null
                    && param.getZ() == null;
        }
        if (reference) {
            return !param.getReferenceId().isBlank() && param.getExplore() == null && param.getDirection() == null
                    && param.getDistance() == null && (SENDER_REFERENCE.equals(param.getReferenceId())
                    ? param.getRadius() == null : radiusValid(param.getRadius(), MAX_REFERENCE_RADIUS));
        }
        if (Boolean.TRUE.equals(param.getExplore())) {
            return param.getDistance() == null && (param.getDirection() == null || param.getDirection() != null)
                    && radiusValid(param.getRadius(), MAX_EXPLORE_RADIUS);
        }
        return false;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static boolean radiusValid(@InfoParam(ParamTag.RANGE) Double radius,
            @InfoParam(ParamTag.CONSTRAINT) double max) {
        return radius == null || finite(radius) && radius >= MIN_SELECTION_RADIUS && radius <= max;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static boolean valid(@InfoParam(ParamTag.GOAL) WalkParam param) {
        return param != null && finite(param.getAngle()) && finite(param.getDistance())
                && param.getDistance() >= MIN_WALK_DISTANCE && param.getDistance() <= MAX_WALK_DISTANCE;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static boolean finite(Double value) {
        return value != null && Double.isFinite(value);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    static boolean finite(@InfoParam(ParamTag.POSITION) Vec3d position) {
        return Double.isFinite(position.x()) && Double.isFinite(position.y()) && Double.isFinite(position.z());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static boolean matches(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.SUBJECT) EntitySnapshot body) {
        return PostureBody.matches(self, body);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static double heading(@InfoParam(ParamTag.ORIENTATION) float yaw, double relativeAngle) {
        return Math.IEEEremainder(yaw + Math.IEEEremainder(relativeAngle, 360), 360);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static Vec3d direction(@InfoParam(ParamTag.DIRECTION) double heading) {
        double angle = Math.toRadians(heading);
        return new Vec3d(-Math.sin(angle), 0, Math.cos(angle));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static Vec3d direction(@InfoParam(ParamTag.ORIENTATION) float yaw,
            @InfoParam(ParamTag.DIRECTION) WalkDirection direction) {
        return direction(heading(yaw, switch (direction) {
            case FORWARD -> 0;
            case BACKWARD -> 180;
            case LEFT -> -90;
            case RIGHT -> 90;
        }));
    }
}
