package mcbot.platform.api.aniruf.inventory.backpack.domain;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.inventory.domain.AnirufInventoryOccupiedSlotView;

/** Snapshot of hotbar + main inventory for {@link mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess#readBackpack}. */
@Data
public class AnirufReadBackpackResult extends AnirufResult {
    @InfoParam(ParamTag.COLLECTION)
    List<AnirufInventoryOccupiedSlotView> occupiedSlots = new ArrayList<>();
    /** Selected hotbar slot {@code 0–8}. */
    @InfoParam(ParamTag.IDENTITY)
    int selectedHotbarIndex;
    /** Total storage slots ({@code 36} for survival player grid). */
    @InfoParam(ParamTag.CAPACITY)
    int capacity;
}