package mcbot.aniruf.backpack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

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
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

public class BuildingBlockStockTest {

    private static final Set<String> ALLOWED = Set.of("minecraft:dirt", "minecraft:cobblestone");

    @Test
    public void selectHotbarSlot_prefersLowerIndexWhenRequested() {
        var access = backpack(List.of(slot(2, "minecraft:cobblestone", 4), slot(0, "minecraft:dirt", 3)));
        AnirufRef self = new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
        var chosen = BuildingBlockStock.selectHotbarSlot(access, self, List.copyOf(ALLOWED), true);
        assertNotNull(chosen);
        assertEquals(0, chosen.getSlotIndex());
        assertEquals("minecraft:dirt", chosen.getStack().getItemId());
    }

    @Test
    public void qualifiedBlockCount_sumsHotbarOnly() {
        var access = backpack(List.of(slot(0, "minecraft:dirt", 2), slot(12, "minecraft:dirt", 9)));
        int count = BuildingBlockStock.qualifiedBlockCount(
                access, new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld")), ALLOWED);
        assertEquals(2, count);
    }

    @Test
    public void selectHotbarSlot_returnsNullWhenNoEligibleSlot() {
        var access = backpack(List.of(slot(0, "minecraft:stick", 1)));
        AnirufRef self = new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
        assertNull(BuildingBlockStock.selectHotbarSlot(access, self, List.copyOf(ALLOWED), true));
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

    private static AnirufBackpackAccess backpack(List<AnirufInventoryOccupiedSlotView> slots) {
        return new AnirufBackpackAccess() {
            @Override
            public AnirufReadBackpackResult readBackpack(AnirufRef self) {
                var result = new AnirufReadBackpackResult();
                result.setOccupiedSlots(slots);
                return result;
            }

            @Override
            public AnirufSelectHotbarResult selectHotbarSlot(AnirufRef self, AnirufSelectHotbarParam param) {
                return new AnirufSelectHotbarResult();
            }
        };
    }
}