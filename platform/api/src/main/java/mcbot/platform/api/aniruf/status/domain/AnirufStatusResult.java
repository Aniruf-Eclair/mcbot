package mcbot.platform.api.aniruf.status.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;

/** Raw health, food, air and armor points before display rounding or scaling. */
@Data
@EqualsAndHashCode(callSuper = true)
public class AnirufStatusResult extends AnirufResult {
    @InfoParam({ParamTag.HEALTH, ParamTag.CURRENT})
    private Float health;
    @InfoParam({ParamTag.HEALTH, ParamTag.CAPACITY})
    private Float maxHealth;
    @InfoParam({ParamTag.HUNGER, ParamTag.CURRENT})
    private Integer foodLevel;
    @InfoParam({ParamTag.SATURATION, ParamTag.CURRENT})
    private Float saturationLevel;
    /** Air supply in ticks, which can be negative while drowning. */
    @InfoParam(value = {ParamTag.OXYGEN, ParamTag.CURRENT}, unit = InfoUnit.TICK)
    private Integer airSupply;
    @InfoParam(value = {ParamTag.OXYGEN, ParamTag.CAPACITY}, unit = InfoUnit.TICK)
    private Integer maxAirSupply;
    @InfoParam({ParamTag.ARMOR, ParamTag.CURRENT})
    private Integer armorValue;
}
