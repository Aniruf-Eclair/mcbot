package mcbot.aniruf.navigation.route.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

@Data
public final class RouteAnchor {
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private final Vec3d anchor;
    @InfoParam(ParamTag.RANGE)
    private final Double horizontalTolerance;
    @InfoParam(ParamTag.RANGE)
    private final Double verticalTolerance;
    /** Horizontal exclusion around the referenced position, e.g. occupied by an entity. */
    @InfoParam(ParamTag.DISTANCE)
    private final Double minAnchorDistance;
}
