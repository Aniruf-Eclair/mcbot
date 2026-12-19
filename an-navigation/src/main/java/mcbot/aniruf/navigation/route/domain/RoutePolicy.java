package mcbot.aniruf.navigation.route.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/**
 * Immutable opt-in capabilities and preferences for one route. Gap counts unsupported cells,
 * not centre-to-centre distance. Budget counts authorized full blocks. Nonnegative costs are
 * in tick-equivalents per placed block and per cell jumped across, respectively.
 */
@Data
public final class RoutePolicy {
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer maxGap;
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.QUANTITY})
    private final Integer blockBudget;
    @InfoParam(ParamTag.COST)
    private final Double materialCost;
    @InfoParam(ParamTag.COST)
    private final Double gapPenalty;
}
