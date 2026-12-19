package mcbot.platform.api.entity.detail.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;

/** Detached stacks in the entity's hands and armor slots. An empty slot is null. */
@Data
public final class EntityEquipmentView {
    @InfoParam(ParamTag.SUBJECT)
    private final AnirufItemStackView mainHand;
    @InfoParam(ParamTag.SUBJECT)
    private final AnirufItemStackView offHand;
    @InfoParam(ParamTag.POSITION)
    private final AnirufItemStackView head;
    @InfoParam(ParamTag.SUBJECT)
    private final AnirufItemStackView chest;
    @InfoParam(ParamTag.TRAJECTORY)
    private final AnirufItemStackView legs;
    @InfoParam(ParamTag.POSITION)
    private final AnirufItemStackView feet;
}
