package mcbot.aniruf.inventory;

import mcbot.aniruf.backpack.AnirufBackpackQueries;
import mcbot.aniruf.equipment.AnirufEquipmentQueries;
import mcbot.aniruf.mainhand.AnirufMainHandQueries;
import mcbot.aniruf.offhand.AnirufOffhandQueries;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufReadBackpackResult;
import mcbot.platform.api.aniruf.inventory.domain.AnirufInventoryOccupiedSlotView;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.aniruf.inventory.equipment.AnirufEquipmentAccess;
import mcbot.platform.api.aniruf.inventory.equipment.domain.AnirufReadEquipmentResult;
import mcbot.platform.api.aniruf.inventory.mainhand.AnirufMainHandAccess;
import mcbot.platform.api.aniruf.inventory.mainhand.domain.AnirufReadMainHandResult;
import mcbot.platform.api.aniruf.inventory.offhand.AnirufOffhandAccess;
import mcbot.platform.api.aniruf.inventory.offhand.domain.AnirufReadOffhandResult;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Assert;
import org.junit.Test;

public class AnirufInventoryQueriesTest {

    private static AnirufRef stubRef() {
        return new AnirufRef(new EntityRef(java.util.UUID.randomUUID(), "minecraft:overworld"));
    }

    @Test
    public void backpackCountItem_sumsMatchingStacks() {
        AnirufItemStackView dirt = new AnirufItemStackView();
        dirt.setItemId("minecraft:dirt");
        dirt.setCount(4);
        AnirufInventoryOccupiedSlotView slot = new AnirufInventoryOccupiedSlotView();
        slot.setSlotIndex(0);
        slot.setStack(dirt);
        AnirufReadBackpackResult backpack = new AnirufReadBackpackResult();
        backpack.getOccupiedSlots().add(slot);
        AnirufItemStackView moreDirt = new AnirufItemStackView();
        moreDirt.setItemId("minecraft:dirt");
        moreDirt.setCount(6);
        AnirufInventoryOccupiedSlotView slot2 = new AnirufInventoryOccupiedSlotView();
        slot2.setSlotIndex(1);
        slot2.setStack(moreDirt);
        backpack.getOccupiedSlots().add(slot2);

        AnirufBackpackAccess access = new AnirufBackpackAccess() {
            @Override
            public AnirufReadBackpackResult readBackpack(AnirufRef self) {
                return backpack;
            }

            @Override
            public mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarResult selectHotbarSlot(
                    AnirufRef self, mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarParam param) {
                throw new UnsupportedOperationException();
            }
        };
        Assert.assertEquals(10, AnirufBackpackQueries.countItem(access, stubRef(), "minecraft:dirt"));
        Assert.assertEquals(0, AnirufBackpackQueries.countItem(access, stubRef(), "minecraft:stone"));
    }

    @Test
    public void mainHandDiggingTool_heuristic() {
        AnirufItemStackView pick = new AnirufItemStackView();
        pick.setItemId("minecraft:iron_pickaxe");
        pick.setCount(1);
        AnirufReadMainHandResult hand = new AnirufReadMainHandResult();
        hand.setStack(pick);
        AnirufMainHandAccess access = self -> hand;
        Assert.assertTrue(AnirufMainHandQueries.isLikelyDiggingTool(access, stubRef()));

        hand.setStack(null);
        Assert.assertFalse(AnirufMainHandQueries.isLikelyDiggingTool(access, stubRef()));
    }

    @Test
    public void equipmentFullyArmored_requiresAllSlots() {
        AnirufReadEquipmentResult partial = new AnirufReadEquipmentResult();
        partial.setHead(new AnirufItemStackView());
        AnirufEquipmentAccess access = self -> partial;
        Assert.assertFalse(AnirufEquipmentQueries.isFullyArmored(access, stubRef()));

        AnirufReadEquipmentResult full = new AnirufReadEquipmentResult();
        full.setHead(new AnirufItemStackView());
        full.setChest(new AnirufItemStackView());
        full.setLegs(new AnirufItemStackView());
        full.setFeet(new AnirufItemStackView());
        access = self -> full;
        Assert.assertTrue(AnirufEquipmentQueries.isFullyArmored(access, stubRef()));
    }

    @Test
    public void offhandEmpty_whenNullStack() {
        AnirufReadOffhandResult off = new AnirufReadOffhandResult();
        AnirufOffhandAccess access = self -> off;
        Assert.assertTrue(AnirufOffhandQueries.isEmpty(access, stubRef()));
    }
}