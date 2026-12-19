package mcbot.platform.api.entity;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Health snapshot for living entities. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class EntityVitals {
    @InfoParam({ParamTag.HEALTH, ParamTag.CURRENT})
    float health;
    @InfoParam({ParamTag.HEALTH, ParamTag.CAPACITY})
    float maxHealth;
}