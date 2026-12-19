package mcbot.aniruf.navigation.route.domain;

import java.util.List;
import java.util.Set;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.enums.SearchStatus;
import mcbot.aniruf.navigation.terrain.domain.Sampling;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;

/** Unsimplified cost. Exact policy routes use tick-equivalents, selections use ordinary navigation cost. */
@Data
@RequiredArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public final class RouteResult extends AnirufResult {
    @InfoParam(ParamTag.LIMITATION)
    private final Sampling sampling;
    @InfoParam(ParamTag.STATUS)
    private final SearchStatus status;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer expanded;
    @InfoParam(ParamTag.OBSTRUCTION)
    private final Set<Obstruction> blocked;
    @InfoParam(ParamTag.COST)
    private final Double cost;
    @InfoParam(ParamTag.TRAJECTORY)
    private final List<RouteStep> steps;
    @InfoParam(ParamTag.TRAJECTORY)
    private final List<RouteStep> simplified;
    /** Exact final feet on a reached route, including a zero-step route. */
    @InfoParam(ParamTag.POSITION)
    @Setter(AccessLevel.NONE)
    private Vec3d selectedTarget;
    @InfoParam(ParamTag.REASON)
    @Setter(AccessLevel.NONE)
    private RouteRejection rejection;
}
