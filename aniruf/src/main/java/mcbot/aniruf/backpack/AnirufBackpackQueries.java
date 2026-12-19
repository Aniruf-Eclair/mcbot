package mcbot.aniruf.backpack;

import java.util.List;
import mcbot.aniruf.exception.AnirufException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufReadBackpackResult;
import mcbot.platform.api.aniruf.inventory.domain.AnirufInventoryOccupiedSlotView;

/** Gameplay helpers over {@link AnirufBackpackAccess}. */
public final class AnirufBackpackQueries {

    private AnirufBackpackQueries() {}

    @InfoMethod({MethodTag.INVENTORY, MethodTag.OBSERVATION})
    public static AnirufReadBackpackResult read(AnirufBackpackAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        AnirufException.required(access, "backpack");
        AnirufException.required(self, "self");
        return access.readBackpack(self);
    }

    /** Sum stack counts matching {@code itemId} across hotbar + main inventory. */
    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public static int countItem(AnirufBackpackAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.TYPE) String itemId) {
        AnirufException.required(itemId, "itemId");
        AnirufReadBackpackResult backpack = read(access, self);
        int total = 0;
        for (AnirufInventoryOccupiedSlotView slot : backpack.getOccupiedSlots()) {
            if (itemId.equals(slot.getStack().getItemId())) {
                total += slot.getStack().getCount();
            }
        }
        return total;
    }

  /** Non-empty slots only (alias over {@link #read}). */
    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public static List<AnirufInventoryOccupiedSlotView> occupiedSlots(AnirufBackpackAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        return read(access, self).getOccupiedSlots();
    }
}