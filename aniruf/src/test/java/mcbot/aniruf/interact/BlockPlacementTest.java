package mcbot.aniruf.interact;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufReadBackpackResult;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarParam;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarResult;
import mcbot.platform.api.aniruf.inventory.domain.AnirufInventoryOccupiedSlotView;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.aniruf.interact.domain.AnirufPlacementParam;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import mcbot.platform.api.block.BlockRef;
import mcbot.aniruf.interact.domain.BlockPlacementSelectParam;
import mcbot.platform.api.entity.EntityRef;
import mcbot.common.domain.Coords;
import org.junit.Test;

public class BlockPlacementTest {

    @Test
    public void useForPlacement_treatsNullAllowedListAsEmpty() {
        AnirufRef self = new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
        var param = new BlockPlacementSelectParam();
        param.setSupport(new BlockRef("minecraft:overworld", new Coords(0, 63, 0)));
        param.setTarget(new BlockRef("minecraft:overworld", new Coords(1, 64, 0)));
        param.setSupportId("minecraft:stone");
        param.setAllowedItemIds(null);
        AnirufUseParam use = BlockPlacement.useForPlacement(emptyBackpack(), self, param);
        assertNull(use);
    }

    @Test
    public void stackDecremented_matchesPriorPlacementSnapshot() {
        AnirufRef self = new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
        var placed = new AnirufPlacementParam(
                "minecraft:stone",
                new BlockRef("minecraft:overworld", new Coords(1, 64, 0)),
                "minecraft:dirt",
                0,
                3);
        assertTrue(BlockPlacement.stackDecremented(placed, backpackAfterPlace(), self, Set.of("minecraft:dirt")));
        assertFalse(BlockPlacement.stackDecremented(placed, backpackUnchanged(), self, Set.of("minecraft:dirt")));
    }

    private static AnirufBackpackAccess emptyBackpack() {
        return readBackpack(self -> result());
    }

    private static AnirufReadBackpackResult result() {
        return new AnirufReadBackpackResult();
    }

    private static AnirufBackpackAccess backpackAfterPlace() {
        return readBackpack(self -> result(slot(0, "minecraft:dirt", 2)));
    }

    private static AnirufBackpackAccess backpackUnchanged() {
        return readBackpack(self -> result(slot(0, "minecraft:dirt", 3)));
    }

    private static AnirufBackpackAccess readBackpack(java.util.function.Function<AnirufRef, AnirufReadBackpackResult> fn) {
        return new AnirufBackpackAccess() {
            @Override
            public AnirufReadBackpackResult readBackpack(AnirufRef self) {
                return fn.apply(self);
            }

            @Override
            public AnirufSelectHotbarResult selectHotbarSlot(AnirufRef self, AnirufSelectHotbarParam param) {
                return new AnirufSelectHotbarResult();
            }
        };
    }

    private static AnirufReadBackpackResult result(AnirufInventoryOccupiedSlotView slot) {
        var backpack = new AnirufReadBackpackResult();
        backpack.setOccupiedSlots(List.of(slot));
        return backpack;
    }

    private static AnirufInventoryOccupiedSlotView slot(int index, String itemId, int count) {
        AnirufInventoryOccupiedSlotView slot = new AnirufInventoryOccupiedSlotView();
        slot.setSlotIndex(index);
        var stack = new AnirufItemStackView();
        stack.setItemId(itemId);
        stack.setCount(count);
        stack.setTagged(false);
        slot.setStack(stack);
        return slot;
    }
}