package mcbot.aniruf.perception.survey;

import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.perception.survey.enums.SurveyDirection;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

final class SurveyDirectionFilter {
    private static final RelativeDirection[] DIRECTIONS = RelativeDirection.values();

    private SurveyDirectionFilter() {}

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    static boolean matches(@InfoParam(ParamTag.DIRECTION) RelativeDirection observed,
            @InfoParam(ParamTag.CONSTRAINT) SurveyDirection filter) {
        if (observed == null || filter == null) return true;
        return switch (filter) {
            case forward -> observed == RelativeDirection.AHEAD || observed == RelativeDirection.AHEAD_LEFT
                    || observed == RelativeDirection.AHEAD_RIGHT;
            case backward -> observed == RelativeDirection.BEHIND || observed == RelativeDirection.BEHIND_LEFT
                    || observed == RelativeDirection.BEHIND_RIGHT;
            case left -> observed == RelativeDirection.LEFT || observed == RelativeDirection.AHEAD_LEFT
                    || observed == RelativeDirection.BEHIND_LEFT;
            case right -> observed == RelativeDirection.RIGHT || observed == RelativeDirection.AHEAD_RIGHT
                    || observed == RelativeDirection.BEHIND_RIGHT;
        };
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    static double distance(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords origin,
            @InfoParam(ParamTag.POSITION) VecCoords point) {
        return Math.hypot(Math.hypot(point.x() - origin.x(), point.z() - origin.z()), point.y() - origin.y());
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    static RelativeDirection direction(
            @InfoParam(ParamTag.EVIDENCE) SceneObservationFrame frame,
            @InfoParam(ParamTag.POSITION) VecCoords point) {
        var origin = frame.getOrigin();
        double dx = point.x() - origin.x();
        double dz = point.z() - origin.z();
        double dy = point.y() - origin.y();
        if (!Double.isFinite(dx) || !Double.isFinite(dz) || !Double.isFinite(dy)) return null;
        if (dx == 0 && dz == 0) {
            if (dy > 0) return RelativeDirection.ABOVE;
            if (dy < 0) return RelativeDirection.BELOW;
            return RelativeDirection.HERE;
        }
        var yaw = frame.getYaw();
        if (yaw == null || !Float.isFinite(yaw)) return null;
        double bearing = Math.toDegrees(Math.atan2(-dx, dz));
        int sector = (int) Math.round((bearing - yaw % 360) / 45);
        return DIRECTIONS[Math.floorMod(sector, 8)];
    }
}
