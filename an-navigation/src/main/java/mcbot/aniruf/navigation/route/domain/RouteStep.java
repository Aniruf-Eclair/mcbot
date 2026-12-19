package mcbot.aniruf.navigation.route.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.traversal.enums.Movement;

@Data
public final class RouteStep {
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final Vec3d from;
    @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION})
    private final Vec3d to;
    @InfoParam(ParamTag.CATEGORY)
    private final Movement movement;
}
