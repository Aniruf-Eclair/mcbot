package mcbot.aniruf.navigation.route.domain;

import lombok.Data;
import mcbot.aniruf.navigation.route.enums.RouteRejectionStage;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Where planning failed and, when known, the obstruction at that stage. */
@Data
public final class RouteRejection {
    @InfoParam(ParamTag.STATUS)
    private final RouteRejectionStage stage;
    @InfoParam(ParamTag.OBSTRUCTION)
    private final Obstruction obstruction;
}
