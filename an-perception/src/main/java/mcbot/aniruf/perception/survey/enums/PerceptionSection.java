package mcbot.aniruf.perception.survey.enums;

import mcbot.common.information.annotation.InfoValue;
import mcbot.common.information.enums.MethodTag;

public enum PerceptionSection {
    @InfoValue(MethodTag.SELF)
    body,
    @InfoValue(MethodTag.ENTITY)
    nearby,
    @InfoValue(MethodTag.VISION)
    visible,
    @InfoValue(MethodTag.BLOCK)
    block,
    @InfoValue(MethodTag.MEMORY)
    recent,
    @InfoValue(MethodTag.WEATHER)
    climate,
    @InfoValue(MethodTag.TERRAIN)
    environment,
    @InfoValue(MethodTag.EVENT)
    events,
    @InfoValue(MethodTag.INVENTORY)
    inventory,
    @InfoValue(MethodTag.EQUIPMENT)
    equipment,
    @InfoValue(MethodTag.ITEM)
    drops,
    @InfoValue(MethodTag.ENTITY_GROUP)
    groups,
    @InfoValue(MethodTag.ENTITY)
    threats
}
