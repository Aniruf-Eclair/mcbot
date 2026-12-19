package mcbot.platform.api.entity.detail.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Active status effect at the sampling tick. */
@Data
public final class EntityEffectView {
    @InfoParam(ParamTag.TYPE)
    private final String effectId;
    /** Zero-based strength. */
    @InfoParam(ParamTag.QUANTITY)
    private final Integer amplifier;
    /** Remaining game ticks, or -1 for an infinite effect. */
    @InfoParam(ParamTag.DURATION)
    private final Integer durationTicks;
    @InfoParam(ParamTag.STATUS)
    private final boolean ambient;
    @InfoParam(ParamTag.STATUS)
    private final boolean particlesVisible;
    @InfoParam(ParamTag.STATUS)
    private final boolean iconVisible;
}
