package mcbot.aniruf.status.domain;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;

@Data
@EqualsAndHashCode(callSuper = true)
public final class StatusResult extends AnirufResult {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam({ParamTag.HEALTH, ParamTag.CURRENT})
    private final Float health;
    @InfoParam({ParamTag.HEALTH, ParamTag.CAPACITY})
    private final Float maxHealth;
    @InfoParam({ParamTag.HUNGER, ParamTag.CURRENT})
    private final Integer foodLevel;
    @InfoParam({ParamTag.SATURATION, ParamTag.CURRENT})
    private final Float saturationLevel;
    @InfoParam(value = {ParamTag.OXYGEN, ParamTag.CURRENT}, unit = InfoUnit.TICK)
    private final Integer airSupply;
    @InfoParam(value = {ParamTag.OXYGEN, ParamTag.CAPACITY}, unit = InfoUnit.TICK)
    private final Integer maxAirSupply;
    @InfoParam({ParamTag.ARMOR, ParamTag.CURRENT})
    private final Integer armorValue;
    /** Null when omitted or unavailable. An empty list means no active effects. */
    @InfoParam(ParamTag.COLLECTION)
    private final List<EntityEffectView> effects;
}
