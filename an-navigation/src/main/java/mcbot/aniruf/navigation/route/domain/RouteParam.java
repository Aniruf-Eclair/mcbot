package mcbot.aniruf.navigation.route.domain;

import lombok.AccessLevel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;

/** Supply either exact world-space feet or the constraints for selecting a landing. */
@Data
@RequiredArgsConstructor
@EqualsAndHashCode(callSuper = true)
public final class RouteParam extends AnirufParam {
    @InfoParam(ParamTag.AREA)
    private final NavigationBounds bounds;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private final Vec3d target;
    /** A policy selects resource-aware planning. The two-argument constructor retains ordinary routes. */
    @InfoParam(ParamTag.CONSTRAINT)
    @Setter(AccessLevel.NONE)
    private RoutePolicy policy;
    @InfoParam(ParamTag.GOAL)
    private RouteSelectionParam selection;
    /** A walking destination must retain ground under its centre even after a vertical transition. */
    @InfoParam(ParamTag.CONSTRAINT)
    private boolean requireCentreSupport;
    /** Only walking legs may substitute a closer, confirmed landing. */
    @InfoParam(ParamTag.GOAL)
    private RouteApproach approach;

    public RouteParam(@InfoParam(ParamTag.AREA) NavigationBounds bounds,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target,
            @InfoParam(ParamTag.CONSTRAINT) RoutePolicy policy) {
        this(bounds, target);
        this.policy = policy;
    }
}
