package mcbot.aniruf.navigation.route.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** Find the lowest-cost verified landing that satisfies all the supplied constraints. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class RouteSelectionParam extends AnirufParam {
    /** Maximum horizontal distance from the origin, for the whole route. */
    @InfoParam(ParamTag.RANGE)
    private final Double radius;
    /** Minimum horizontal displacement, also the minimum forward projection when directed. */
    @InfoParam(ParamTag.CONSTRAINT)
    private final Double minDisplacement;
    /** Total ordinary navigation cost for this route. */
    @InfoParam(ParamTag.COST)
    private final Double maxCost;
    @InfoParam(ParamTag.DIRECTION)
    private RouteDirection direction;
    @InfoParam(ParamTag.TARGET)
    private RouteAnchor anchor;
    /** Reuse the request origin across replans. Null uses the initial feet of this sample. */
    @InfoParam(ParamTag.POSITION)
    private Vec3d frozenOrigin;
}
