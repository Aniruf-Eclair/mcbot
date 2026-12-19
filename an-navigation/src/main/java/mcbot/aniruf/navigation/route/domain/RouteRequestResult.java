package mcbot.aniruf.navigation.route.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Route request for one leg, plus whether that leg is a relay. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class RouteRequestResult extends AnirufResult {
    @InfoParam(ParamTag.GOAL)
    private final RouteParam request;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean relay;
}
