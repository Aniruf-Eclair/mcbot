package mcbot.aniruf.navigation.route.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;

/** Body and goal facts used to package one route request. Callers choose the radii. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class RouteRequestParam extends AnirufParam {
    @InfoParam(ParamTag.POSITION)
    private final Vec3d feet;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private final Vec3d target;
    /** Goal origin. Null uses {@link #firstFeet} when a goal is present. */
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final Vec3d origin;
    @InfoParam(ParamTag.POSITION)
    private final Vec3d firstFeet;
    @InfoParam(ParamTag.DIRECTION)
    private final Vec3d direction;
    /** Landing radius of an explore or reference goal. Null selects an exact target. */
    @InfoParam(ParamTag.RANGE)
    private final Double goalRadius;
    @InfoParam(ParamTag.REFERENCE)
    private final boolean reference;
    @InfoParam(ParamTag.TARGET)
    private final RouteAnchor anchor;
    @InfoParam(ParamTag.DISTANCE)
    private final Double forwardAlongRequest;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean publicRequest;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean requireWalkEnvelope;
    @InfoParam(ParamTag.CONSTRAINT)
    private final RoutePolicy inventory;
    /** Previous leg policy. Prefetch treats null as a fixed 16-block sample. */
    @InfoParam(ParamTag.CONSTRAINT)
    private final RoutePolicy retainedPolicy;
    @InfoParam(ParamTag.AREA)
    private final Box3d bodyBox;
    /** Standing height for the sample cap. Null when the body is not expanded into a live scene. */
    @InfoParam(ParamTag.DISTANCE)
    private final Double standingHeight;
    /**
     * Horizontal radius for the sample and landing selection.
     * Null on an exact target. A reference caller passes its travel radius, not the approach radius.
     */
    @InfoParam(ParamTag.RANGE)
    private final Double travelRadius;
    /** Arrival slack added to an exploration minimum and passed as walking-leg progress. */
    @InfoParam(ParamTag.DISTANCE)
    private final Double arrivalRadius;
}
