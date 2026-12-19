package mcbot.platform.api.aniruf.inventory.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** One non-empty storage slot in the player inventory grid (hotbar + main). */
@Data
public class AnirufInventoryOccupiedSlotView {
    /** Container slot index ({@code 0–8} hotbar, {@code 9–35} main inventory). */
    @InfoParam(ParamTag.IDENTITY)
    int slotIndex;
    @InfoParam(ParamTag.SUBJECT)
    AnirufItemStackView stack;
}