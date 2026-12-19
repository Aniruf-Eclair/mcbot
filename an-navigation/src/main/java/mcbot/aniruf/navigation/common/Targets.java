package mcbot.aniruf.navigation.common;

import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.constant.NavigationLimits;
import mcbot.aniruf.navigation.exception.NavigationException;

public final class Targets {
    private Targets() {}

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static Vec3d require(@InfoParam(ParamTag.POSITION) Vec3d point) {
        if (point == null || !Double.isFinite(point.x()) || !Double.isFinite(point.y())
                || !Double.isFinite(point.z())) throw new NavigationException("Expected finite feet coordinates");
        return point;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    public static List<Vec3d> freeze(@InfoParam({ParamTag.TARGET, ParamTag.POSITION}) List<Vec3d> targets) {
        if (targets == null || targets.size() > NavigationLimits.MAX_TARGETS) {
            throw new NavigationException("Expected at most " + NavigationLimits.MAX_TARGETS + " targets");
        }
        targets.forEach(Targets::require);
        return List.copyOf(targets);
    }
}
