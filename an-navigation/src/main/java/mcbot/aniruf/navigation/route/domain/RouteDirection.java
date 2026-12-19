package mcbot.aniruf.navigation.route.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

@Data
public final class RouteDirection {
    @InfoParam(ParamTag.DIRECTION)
    private final Vec3d direction;
    @InfoParam(ParamTag.RANGE)
    private final Double halfAngleDegrees;
    /** Maximum horizontal displacement behind the origin at any point of the route. */
    @InfoParam(ParamTag.CONSTRAINT)
    private final Double maxReverseDisplacement;
}
