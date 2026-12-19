package mcbot.aniruf.backpack;

import static mcbot.aniruf.backpack.constant.BackpackLimits.HOTBAR_SIZE;

import java.util.Collection;
import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.domain.AnirufInventoryOccupiedSlotView;

/** Hotbar qualified building-block counting and slot selection. */
public final class BuildingBlockStock {

    private BuildingBlockStock() {}

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public static int qualifiedBlockCount(
            AnirufBackpackAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.CONSTRAINT) Collection<String> allowedItemIds) {
        if (access == null || self == null || allowedItemIds == null || allowedItemIds.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (AnirufInventoryOccupiedSlotView slot : AnirufBackpackQueries.read(access, self).getOccupiedSlots()) {
            if (eligible(slot, allowedItemIds)) {
                total += slot.getStack().getCount();
            }
        }
        return total;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public static AnirufInventoryOccupiedSlotView selectHotbarSlot(
            AnirufBackpackAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.CONSTRAINT) List<String> allowedItemIds,
            @InfoParam(ParamTag.STATUS) boolean preferLowerHotbarIndex) {
        if (access == null || self == null || allowedItemIds == null || allowedItemIds.isEmpty()) {
            return null;
        }
        AnirufInventoryOccupiedSlotView chosen = null;
        int best = Integer.MAX_VALUE;
        for (AnirufInventoryOccupiedSlotView slot : AnirufBackpackQueries.read(access, self).getOccupiedSlots()) {
            if (!eligible(slot, allowedItemIds)) {
                continue;
            }
            int priority = preferLowerHotbarIndex ? slot.getSlotIndex() : allowedItemIds.indexOf(slot.getStack().getItemId());
            if (priority < 0 || priority >= best) {
                continue;
            }
            chosen = slot;
            best = priority;
        }
        return chosen;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public static boolean isEligibleHotbarSlot(
            @InfoParam(ParamTag.TYPE) AnirufInventoryOccupiedSlotView slot,
            @InfoParam(ParamTag.CONSTRAINT) Collection<String> allowedItemIds) {
        return eligible(slot, allowedItemIds);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    private static boolean eligible(
            @InfoParam(ParamTag.TYPE) AnirufInventoryOccupiedSlotView slot,
            @InfoParam(ParamTag.CONSTRAINT) Collection<String> allowedItemIds) {
        if (slot == null) {
            return false;
        }
        var stack = slot.getStack();
        return slot.getSlotIndex() >= 0
                && slot.getSlotIndex() < HOTBAR_SIZE
                && stack != null
                && stack.getCount() > 0
                && !stack.isTagged()
                && stack.getItemId() != null
                && allowedItemIds.contains(stack.getItemId());
    }
}