package mcbot.platform.api.aniruf.inventory.equipment.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;

/** Armor slot snapshots; each field is {@code null} when empty. */
@Data
public class AnirufReadEquipmentResult extends AnirufResult {
    @InfoParam(ParamTag.POSITION)
    AnirufItemStackView head;
    @InfoParam(ParamTag.SUBJECT)
    AnirufItemStackView chest;
    @InfoParam(ParamTag.TRAJECTORY)
    AnirufItemStackView legs;
    @InfoParam(ParamTag.POSITION)
    AnirufItemStackView feet;
}