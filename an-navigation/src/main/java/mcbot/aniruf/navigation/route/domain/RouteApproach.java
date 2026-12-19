package mcbot.aniruf.navigation.route.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** Fixed trip destination and the caller's minimum useful reduction in remaining distance. */
@Data
public final class RouteApproach {
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private final Vec3d target;
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.DISTANCE})
    private final Double minimumProgress;
}
