package mcbot.aniruf.status;

import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.status.domain.StatusParam;
import mcbot.aniruf.status.domain.StatusResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.status.AnirufStatusRead;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;

@RequiredArgsConstructor
public final class StatusQuery implements AnirufQuery<StatusParam, StatusResult> {
    private final AnirufStatusRead status;
    private final EntityDetailRead details;

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<StatusResult> prepare(@InfoParam(ParamTag.GOAL) StatusParam param) {
        return frame -> QueryStep.ready(read(frame, param));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    public StatusResult read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) StatusParam param) {
        var state = frame.read(AnirufStatusResult.class, status, () -> status.read(frame.self()));
        var effects = param.isIncludeEffects() ? frame.read(EntityEffectView[].class, details,
                () -> details.effects(frame.self().entity()).map(list -> list.toArray(EntityEffectView[]::new))
                        .orElse(null)) : null;
        return new StatusResult(frame.tick(), state.getHealth(), state.getMaxHealth(), state.getFoodLevel(),
                state.getSaturationLevel(), state.getAirSupply(), state.getMaxAirSupply(), state.getArmorValue(),
                effects == null ? null : List.of(effects));
    }
}
