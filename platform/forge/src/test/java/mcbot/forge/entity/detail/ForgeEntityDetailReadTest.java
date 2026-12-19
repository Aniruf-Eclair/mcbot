package mcbot.forge.entity.detail;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.common.spatial.Box3d;
import mcbot.forge.aniruf.inventory.menu.ForgeAnirufMenuTest;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.junit.BeforeClass;
import org.junit.Test;

public class ForgeEntityDetailReadTest {
    @BeforeClass
    public static void registries() throws ReflectiveOperationException {
        ForgeAnirufMenuTest.registries();
    }

    @Test
    public void geometryKeepsSubBlockBoundsAndCurrentDimensions() {
        var box = new AABB(-2.718, 71.125, 0.001, -2.312, 71.375, 0.125);
        var geometry = ForgeEntityDetailRead.geometryView(Pose.CROUCHING, 0.6f, 1.5f, 1.27f, box);
        assertEquals("crouching", geometry.getPose());
        assertEquals(0.6f, geometry.getWidth(), 0f);
        assertEquals(1.5f, geometry.getHeight(), 0f);
        assertEquals(1.27f, geometry.getEyeHeight(), 0f);
        assertEquals(new Box3d(-2.718, 71.125, 0.001, -2.312, 71.375, 0.125), geometry.getBounds());
    }

    @Test
    public void inapplicableDetailsDifferFromEmptyLivingSlotsAndEffects() {
        assertTrue(ForgeEntityDetailRead.equipmentView(null).isEmpty());
        assertTrue(ForgeEntityDetailRead.effectViews(null).isEmpty());
        assertNull(ForgeEntityDetailRead.equipmentView(slot -> ItemStack.EMPTY).orElseThrow().getHead());
        assertEquals(List.of(), ForgeEntityDetailRead.effectViews(List.of()).orElseThrow());
    }

    @Test
    public void droppedItemSnapshotIsDetached() {
        assertTrue(ForgeEntityDetailRead.droppedItemView(null).isEmpty());
        assertTrue(ForgeEntityDetailRead.droppedItemView(ItemStack.EMPTY).isEmpty());
        var diamonds = new ItemStack(Items.DIAMOND, 11);
        var item = ForgeEntityDetailRead.droppedItemView(diamonds).orElseThrow();
        diamonds.shrink(5);
        assertEquals("minecraft:diamond", item.getItemId());
        assertEquals(11, item.getCount());
        assertNull(item.getDurabilityRemaining());
        assertEquals(6, ForgeEntityDetailRead.droppedItemView(diamonds).orElseThrow().getCount());
    }

    @Test
    public void handsArmorAndDurabilityReflectTheSampledSlot() {
        var helmet = new ItemStack(Items.IRON_HELMET);
        helmet.setDamageValue(9);
        var slots = Map.of(
                EquipmentSlot.HEAD, helmet,
                EquipmentSlot.MAINHAND, new ItemStack(Items.APPLE),
                EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH),
                EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE),
                EquipmentSlot.LEGS, new ItemStack(Items.CHAINMAIL_LEGGINGS));
        var equipment = ForgeEntityDetailRead.equipmentView(slot -> slots.getOrDefault(slot, ItemStack.EMPTY))
                .orElseThrow();
        assertEquals("minecraft:iron_helmet", equipment.getHead().getItemId());
        assertEquals(Integer.valueOf(helmet.getMaxDamage() - 9), equipment.getHead().getDurabilityRemaining());
        assertEquals("minecraft:apple", equipment.getMainHand().getItemId());
        assertEquals("minecraft:torch", equipment.getOffHand().getItemId());
        assertEquals("minecraft:leather_chestplate", equipment.getChest().getItemId());
        assertEquals("minecraft:chainmail_leggings", equipment.getLegs().getItemId());
        assertNull(equipment.getFeet());
    }

    @Test
    public void effectIdsAreSortedAndDurationsAndDisplayFlagsPreserved() {
        var effects = ForgeEntityDetailRead.effectViews(List.of(
                new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 84, 2, false, true, false),
                new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, true, false, true)))
                .orElseThrow();
        assertEquals(2, effects.size());
        assertEquals("minecraft:night_vision", effects.get(0).getEffectId());
        assertEquals(Integer.valueOf(-1), effects.get(0).getDurationTicks());
        assertTrue(effects.get(0).isAmbient());
        assertTrue(effects.get(0).isIconVisible());
        assertFalse(effects.get(0).isParticlesVisible());
        assertEquals("minecraft:speed", effects.get(1).getEffectId());
        assertEquals(Integer.valueOf(2), effects.get(1).getAmplifier());
        assertEquals(Integer.valueOf(84), effects.get(1).getDurationTicks());
    }

    @Test
    public void invalidDimensionFailsBeforeWorldLookupEvenForTheControlledBody() {
        EntityDetailRead read = new ForgeEntityDetailRead(() -> null);
        var ref = new AnirufRef(new EntityRef(UUID.randomUUID(), "invalid dimension")).entity();
        assertThrows(ForgeException.class, () -> read.geometry(ref));
        assertThrows(ForgeException.class, () -> read.effects(ref));
        assertThrows(ForgeException.class, () -> read.equipment(ref));
        assertThrows(ForgeException.class, () -> read.droppedItem(ref));
    }
}
