package mcbot.aniruf.navigation.route.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** One point checked against a landing the caller already sized. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class RouteLandingParam extends AnirufParam {
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final Vec3d origin;
    @InfoParam(ParamTag.DIRECTION)
    private final Vec3d direction;
    /** Approach or explore radius used by the anchor ring. */
    @InfoParam(ParamTag.RANGE)
    private final Double radius;
    /** Horizontal radius of the whole landing, already chosen by the caller. */
    @InfoParam(ParamTag.RANGE)
    private final Double travelRadius;
    @InfoParam(ParamTag.REFERENCE)
    private final boolean reference;
    @InfoParam(ParamTag.TARGET)
    private final RouteAnchor anchor;
    @InfoParam(ParamTag.POSITION)
    private final Vec3d firstFeet;
    @InfoParam(ParamTag.POSITION)
    private final Vec3d point;
    /** Arrival slack subtracted when an exploration landing sets its minimum step. */
    @InfoParam(ParamTag.DISTANCE)
    private final Double arrivalRadius;
}
