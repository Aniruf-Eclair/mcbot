package mcbot.forge.aniruf.inventory.menu;

import static org.junit.Assert.*;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import mcbot.aniruf.ui.AnirufMenuPanel;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.registries.GameData;
import org.junit.BeforeClass;
import org.junit.Test;

public class ForgeAnirufMenuTest {
    @BeforeClass
    public static void registries() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        // As in the original MinecraftTestBootstrap, initialize the registries only. Plain JUnit
        // lacks the ModLauncher event transformations required to start Forge networking.
        var ready = Bootstrap.class.getDeclaredField("isBootstrapped");
        ready.setAccessible(true);
        if (!ready.getBoolean(null)) {
            ready.setBoolean(null, true);
            BuiltInRegistries.bootStrap();
            GameData.vanillaSnapshot();
        }
    }

    private static ForgeAnirufMenu client(Inventory inventory) {
        var data = new FriendlyByteBuf(Unpooled.buffer());
        try {
            data.writeVarInt(84);
            return ForgeAnirufMenu.TYPE.create(11, inventory, data);
        } finally {
            data.release();
        }
    }

    @Test
    public void collapsedMenuAllowsOnlyCompanionEditsButSyncsBothInventories() {
        Inventory inventory = new Inventory(null);
        var menu = client(inventory);
        assertFalse(menu.expanded());
        assertEquals(82, menu.slots.size());
        for (var slot : menu.slots) {
            boolean own = slot.index >= 41;
            assertEquals(!own, slot.isActive());
            if (own) {
                var other = menu.getSlot(slot.index - 41);
                assertSame(inventory, slot.container);
                assertEquals(other.x + AnirufMenuPanel.PLAYER_PANEL_X, slot.x);
                assertEquals(other.y, slot.y);
                assertEquals(other.getContainerSlot(), slot.getContainerSlot());
            }
            var stack = new ItemStack(Items.DIAMOND, 5);
            menu.setItem(slot.index, 1, stack);
            assertEquals(!own, menu.canDragTo(slot));
            assertEquals(!own, menu.canTakeItemForPickAll(stack, slot));
            assertEquals(!own, slot.mayPickup(null));
            assertEquals(!own && (slot.index < 36 || slot.index == 40), slot.mayPlace(stack));
            assertTrue(menu.quickMoveStack(null, slot.index).isEmpty());
            if (own) {
                slot.setByPlayer(ItemStack.EMPTY);
                assertTrue(slot.remove(3).isEmpty());
            }
            assertSame(stack, slot.getItem());
            assertEquals(5, stack.getCount());
        }
    }

    @Test
    public void collapsedMenuLimitsHotkeysDoubleClicksAndDragToVisibleSlots() {
        var menu = client(new Inventory(null));
        for (var slot : menu.slots) {
            for (int button : new int[]{0, 1}) {
                assertEquals(slot.isActive(), menu.acceptsClick(slot.index, button, ClickType.PICKUP));
                assertEquals(slot.isActive(), menu.acceptsClick(slot.index, button, ClickType.PICKUP_ALL));
                assertEquals(slot.isActive(), menu.acceptsClick(slot.index,
                        AbstractContainerMenu.getQuickcraftMask(1, button), ClickType.QUICK_CRAFT));
                assertFalse(menu.acceptsClick(slot.index, button, ClickType.QUICK_MOVE));
            }
            for (int key = 0; key < 9; key++) assertFalse(menu.acceptsClick(slot.index, key, ClickType.SWAP));
            assertFalse(menu.acceptsClick(slot.index, 40, ClickType.SWAP));
            assertFalse(menu.acceptsClick(slot.index, 0, ClickType.THROW));
            assertFalse(menu.acceptsClick(slot.index, 2, ClickType.CLONE));
        }
        for (int button : new int[]{0, 1}) {
            assertTrue(menu.acceptsClick(-999, AbstractContainerMenu.getQuickcraftMask(0, button), ClickType.QUICK_CRAFT));
            assertTrue(menu.acceptsClick(-999, AbstractContainerMenu.getQuickcraftMask(2, button), ClickType.QUICK_CRAFT));
        }
        assertFalse(menu.acceptsClick(-999, 1, ClickType.QUICK_CRAFT));
        assertFalse(menu.acceptsClick(-999, 8, ClickType.QUICK_CRAFT));
    }

    @Test
    public void closingAfterASplitRestoresTheOriginalHotbarStackWithoutDuplicating() {
        var inventory = new Inventory(null);
        var menu = client(inventory);
        var hand = menu.getSlot(27);
        var offhand = menu.getSlot(40);
        var apples = new ItemStack(Items.APPLE, 11);
        apples.getOrCreateTag().putString("marker", "companion");
        hand.setByPlayer(apples);
        menu.setCarried(hand.safeTake(6, 64, null));
        assertFalse(menu.acceptsButton(ForgeAnirufMenu.EXPAND_INVENTORY));
        assertFalse(menu.acceptsButton(1));
        offhand.safeInsert(menu.getCarried(), 2);
        assertEquals(4, menu.getCarried().getCount());
        assertTrue(menu.releaseCompanionCursor(true).isEmpty());
        assertTrue(menu.getCarried().isEmpty());
        assertTrue(menu.releaseCompanionCursor(true).isEmpty());
        assertEquals(9, hand.getItem().getCount());
        assertEquals(2, offhand.getItem().getCount());
        assertEquals("companion", offhand.getItem().getTag().getString("marker"));
        assertTrue(menu.getSlot(0).getItem().isEmpty());
        assertTrue(inventory.isEmpty());
    }

    @Test
    public void exchangesKeepTheInitialVacancyEvenWithNoFreeStorage() {
        var menu = client(new Inventory(null));
        var offhand = menu.getSlot(40);
        offhand.setByPlayer(new ItemStack(Items.APPLE));
        for (int i = 0; i < 36; i++) menu.getSlot(i).setByPlayer(new ItemStack(Items.CARROT, 64));
        menu.getSlot(27).setByPlayer(new ItemStack(Items.DIAMOND, 5));
        menu.setCarried(offhand.safeTake(1, 1, null));
        for (int i : new int[]{0, 27}) {
            var target = menu.getSlot(i);
            var incoming = menu.getCarried();
            menu.setCarried(target.getItem());
            target.setByPlayer(incoming);
        }
        assertTrue(menu.releaseCompanionCursor(true).isEmpty());
        assertTrue(menu.getSlot(0).getItem().is(Items.APPLE));
        assertTrue(menu.getSlot(27).getItem().is(Items.CARROT));
        assertEquals(64, menu.getSlot(27).getItem().getCount());
        assertTrue(offhand.getItem().is(Items.DIAMOND));
        assertEquals(5, offhand.getItem().getCount());
    }

    @Test
    public void closingAfterConcurrentFillOrInvalidationNeverInsertsIntoHiddenInventory() {
        var inventory = new Inventory(null);
        var menu = client(inventory);
        var offhand = menu.getSlot(40);
        offhand.setByPlayer(new ItemStack(Items.CARROT, 9));
        menu.setCarried(offhand.safeTake(9, 9, null));
        offhand.setByPlayer(new ItemStack(Items.DIAMOND));
        menu.getSlot(27).setByPlayer(new ItemStack(Items.CARROT, 61));
        assertTrue(menu.releaseCompanionCursor(true).isEmpty());
        assertTrue(offhand.getItem().is(Items.DIAMOND));
        assertEquals(64, menu.getSlot(27).getItem().getCount());
        assertEquals(6, menu.getSlot(0).getItem().getCount());

        for (int i = 0; i < 36; i++) menu.getSlot(i).setByPlayer(new ItemStack(Items.CARROT, 64));
        menu.getSlot(8).getItem().shrink(2);
        menu.setCarried(new ItemStack(Items.CARROT, 5));
        assertEquals(3, menu.releaseCompanionCursor(true).getCount());
        assertEquals(64, menu.getSlot(8).getItem().getCount());
        assertTrue(menu.getCarried().isEmpty());
        assertTrue(menu.releaseCompanionCursor(true).isEmpty());

        menu.setCarried(offhand.safeTake(1, 1, null));
        assertTrue(menu.releaseCompanionCursor(false).is(Items.DIAMOND));
        assertTrue(offhand.getItem().isEmpty());
        assertTrue(menu.getCarried().isEmpty());
        assertTrue(inventory.isEmpty());
    }

    @Test
    public void clientCannotChangeOpenStateOrTransferUntilTheServerExpandsIt() {
        var menu = client(new Inventory(null));
        assertEquals(84, menu.companionId());
        assertFalse(menu.allowsSettings(null));
        assertFalse(menu.reopen(null));
        assertTrue(menu.effects().isEmpty());
        for (int button = -1; button <= 10; button++) assertFalse(menu.clickMenuButton(null, button));
        var item = new ItemStack(Items.DIAMOND, 2);
        item.getOrCreateTag().putString("marker", "from companion");
        menu.setItem(0, 1, item);
        assertSame(item, menu.getSlot(0).getItem());
        assertEquals(9, menu.getSlot(0).getContainerSlot());
        assertEquals(0, menu.getSlot(27).getContainerSlot());
        for (int i = 0; i < 4; i++) {
            var armor = menu.getSlot(36 + i);
            assertEquals(39 - i, armor.getContainerSlot());
            assertEquals(8, armor.x);
            assertEquals(8 + i * 18, armor.y);
        }
        var offhand = menu.getSlot(40);
        assertEquals(40, offhand.getContainerSlot());
        assertEquals(77, offhand.x);
        assertEquals(62, offhand.y);
        for (var click : ClickType.values()) {
            for (int index : new int[]{-999, -1, 41, 81, 82}) {
                assertEquals(index == -999 && click == ClickType.QUICK_CRAFT, menu.acceptsClick(index, 0, click));
                menu.clicked(index, 0, click, null);
            }
        }
        menu.clicked(0, 0, ClickType.PICKUP, null);
        assertTrue(menu.quickMoveStack(null, 0).isEmpty());
        assertSame(item, menu.getSlot(0).getItem());
        assertEquals(2, item.getCount());
        assertEquals("from companion", menu.getSlot(0).getItem().getTag().getString("marker"));
        for (int i = 0; i < ForgeAnirufMenuAccess.SIZE; i++) {
            menu.setData(i, 13 + i);
            assertEquals(13 + i, menu.status(i));
        }
        menu.setData(ForgeAnirufMenuAccess.SATURATION, 75);
        menu.setData(ForgeAnirufMenuAccess.AIR, -12);
        menu.setData(ForgeAnirufMenuAccess.MAX_AIR, 300);
        assertEquals(75, menu.status(ForgeAnirufMenuAccess.SATURATION));
        assertEquals(-12, menu.status(ForgeAnirufMenuAccess.AIR));
        assertEquals(300, menu.status(ForgeAnirufMenuAccess.MAX_AIR));
    }

    @Test
    public void menuSyncUpdatesViewerSaturationIndependentlyOfFoodAndCompanion() {
        var menu = client(new Inventory(null));
        menu.setData(ForgeAnirufMenuAccess.FOOD, 12);
        menu.setData(ForgeAnirufMenuAccess.SATURATION, 25);
        menu.setData(ForgeAnirufMenuAccess.VIEWER_FOOD, 20);
        menu.setData(ForgeAnirufMenuAccess.VIEWER_SATURATION, 50);
        assertFalse(menu.expanded());
        menu.setData(ForgeAnirufMenuAccess.SIZE, 1);
        assertEquals(20, menu.food(true));
        assertEquals(50, menu.saturationTenths(true));
        menu.setData(ForgeAnirufMenuAccess.VIEWER_SATURATION, 40);
        assertEquals(20, menu.food(true));
        assertEquals(40, menu.saturationTenths(true));
        assertEquals(12, menu.food(false));
        assertEquals(25, menu.saturationTenths(false));
        menu.setData(ForgeAnirufMenuAccess.SATURATION, 0);
        assertEquals(0, menu.saturationTenths(false));
        assertEquals(40, menu.saturationTenths(true));
        assertTrue(menu.expanded());
    }

    @Test
    public void expansionBelongsToOneMenuAndReclosingLeavesCompanionEditable() {
        var menu = client(new Inventory(null));
        var other = client(new Inventory(null));
        assertTrue(menu.acceptsButton(ForgeAnirufMenu.EXPAND_INVENTORY));
        assertFalse(menu.acceptsButton(ForgeAnirufMenu.COLLAPSE_INVENTORY));
        assertFalse(menu.acceptsButton(11));
        menu.setData(ForgeAnirufMenuAccess.SIZE, 1);
        assertTrue(menu.expanded());
        assertFalse(menu.acceptsButton(ForgeAnirufMenu.EXPAND_INVENTORY));
        assertTrue(menu.acceptsButton(ForgeAnirufMenu.COLLAPSE_INVENTORY));
        menu.setCarried(new ItemStack(Items.APPLE));
        assertFalse(menu.acceptsButton(ForgeAnirufMenu.COLLAPSE_INVENTORY));
        assertFalse(menu.acceptsButton(0));
        menu.setCarried(ItemStack.EMPTY);
        assertFalse(other.expanded());
        assertTrue(menu.slots.stream().allMatch(slot -> slot.isActive()));
        assertTrue(menu.canDragTo(menu.getSlot(41)));
        assertTrue(menu.canTakeItemForPickAll(ItemStack.EMPTY, menu.getSlot(0)));
        menu.setItem(0, 1, new ItemStack(Items.DIAMOND, 2));
        menu.setData(ForgeAnirufMenuAccess.SIZE, 0);
        assertFalse(menu.expanded());
        assertFalse(menu.getSlot(41).isActive());
        assertFalse(menu.acceptsClick(41, 0, ClickType.PICKUP));
        assertTrue(menu.acceptsClick(0, 0, ClickType.PICKUP));
        assertFalse(menu.acceptsClick(0, 0, ClickType.SWAP));
        assertFalse(menu.acceptsClick(0, 0, ClickType.QUICK_MOVE));
        assertTrue(menu.quickMoveStack(null, 0).isEmpty());
        assertEquals(2, menu.getSlot(0).getItem().getCount());
    }

    @Test
    public void singlePanelStillEnforcesArmorLimitsAndBindingCurse() {
        var menu = client(new Inventory(null));
        var head = menu.getSlot(36);
        var helmet = new ItemStack(Items.IRON_HELMET);
        helmet.enchant(Enchantments.BINDING_CURSE, 1);
        menu.setItem(head.index, 1, helmet);
        assertEquals(1, head.getMaxStackSize());
        assertFalse(head.mayPickup(null));
        assertTrue(head.safeTake(1, 1, null).isEmpty());
        assertSame(helmet, head.getItem());
        assertFalse(head.mayPlace(new ItemStack(Items.APPLE)));
    }

    @Test
    public void shiftClickMergesBothWaysAndPreservesTheRemainderInAFullInventory() {
        Inventory inventory = new Inventory(null);
        var menu = client(inventory);
        menu.setData(ForgeAnirufMenuAccess.SIZE, 1);
        menu.setItem(27, 1, new ItemStack(Items.DIAMOND, 10));
        for (int i = 0; i < 36; i++) inventory.setItem(i, new ItemStack(Items.DIAMOND, 64));
        inventory.getItem(9).shrink(4);
        assertEquals(10, menu.quickMoveStack(null, 27).getCount());
        assertEquals(64, inventory.getItem(9).getCount());
        assertEquals(6, menu.getSlot(27).getItem().getCount());
        assertTrue(menu.quickMoveStack(null, 27).isEmpty());
        assertEquals(6, menu.getSlot(27).getItem().getCount());
        assertEquals(64, menu.quickMoveStack(null, 41).getCount());
        assertTrue(inventory.getItem(9).isEmpty());
        assertEquals(64, menu.getSlot(27).getItem().getCount());
        assertEquals(6, menu.getSlot(0).getItem().getCount());
        for (int index : new int[]{-999, -1, 82, Integer.MAX_VALUE}) assertTrue(menu.quickMoveStack(null, index).isEmpty());
    }

    @Test
    public void equipmentAndOffhandUnequipToViewerStorageAndRespectBinding() {
        Inventory inventory = new Inventory(null);
        var menu = client(inventory);
        menu.setData(ForgeAnirufMenuAccess.SIZE, 1);
        for (int start : new int[]{0, 41}) {
            var head = menu.getSlot(start + 36);
            var offhand = menu.getSlot(start + 40);
            assertEquals(1, head.getMaxStackSize());
            assertEquals(64, offhand.getMaxStackSize());
            var helmet = new ItemStack(Items.IRON_HELMET);
            helmet.enchant(Enchantments.BINDING_CURSE, 1);
            menu.setItem(head.index, 1, helmet);
            assertFalse(head.mayPickup(null));
            assertTrue(menu.quickMoveStack(null, head.index).isEmpty());
            menu.setItem(head.index, 2, new ItemStack(Items.IRON_HELMET));
            assertTrue(menu.quickMoveStack(null, head.index).is(Items.IRON_HELMET));
            assertTrue(inventory.getItem(9).is(Items.IRON_HELMET));
            assertTrue(head.getItem().isEmpty());
            var apples = new ItemStack(Items.APPLE, 5);
            assertTrue(offhand.mayPlace(apples));
            menu.setItem(offhand.index, 3, apples);
            assertEquals(5, menu.quickMoveStack(null, offhand.index).getCount());
            assertEquals(5, inventory.getItem(10).getCount());
            assertTrue(offhand.getItem().isEmpty());
            inventory.clearContent();
        }
    }

    @Test
    public void nativeClickGateAllowsSplittingAndDragButRejectsDropsClonesAndUnsafeSwaps() {
        var inventory = new Inventory(null);
        var menu = client(inventory);
        menu.setData(ForgeAnirufMenuAccess.SIZE, 1);
        for (var click : ClickType.values()) {
            assertFalse(menu.acceptsClick(-1, 0, click));
            assertFalse(menu.acceptsClick(82, 0, click));
            assertEquals(click == ClickType.QUICK_CRAFT, menu.acceptsClick(-999, 0, click));
        }
        for (int button : new int[]{0, 1}) {
            assertTrue(menu.acceptsClick(0, button, ClickType.PICKUP));
            assertTrue(menu.acceptsClick(41, button, ClickType.QUICK_MOVE));
            assertTrue(menu.acceptsClick(68, button, ClickType.PICKUP_ALL));
            assertTrue(menu.acceptsClick(-999, AbstractContainerMenu.getQuickcraftMask(0, button), ClickType.QUICK_CRAFT));
            assertTrue(menu.acceptsClick(27, AbstractContainerMenu.getQuickcraftMask(1, button), ClickType.QUICK_CRAFT));
            assertTrue(menu.acceptsClick(-999, AbstractContainerMenu.getQuickcraftMask(2, button), ClickType.QUICK_CRAFT));
        }
        assertFalse(menu.acceptsClick(-999, 1, ClickType.QUICK_CRAFT));
        assertFalse(menu.acceptsClick(-999, 8, ClickType.QUICK_CRAFT));
        assertFalse(menu.acceptsClick(0, 0, ClickType.THROW));
        assertFalse(menu.acceptsClick(0, 2, ClickType.CLONE));
        assertFalse(menu.acceptsClick(0, 36, ClickType.SWAP));
        assertTrue(menu.acceptsClick(0, 40, ClickType.SWAP));
        inventory.setItem(0, new ItemStack(Items.CARVED_PUMPKIN, 2));
        assertTrue(menu.acceptsClick(36, 0, ClickType.SWAP));
        menu.setItem(36, 1, new ItemStack(Items.IRON_HELMET));
        assertFalse(menu.acceptsClick(36, 0, ClickType.SWAP));
        inventory.getItem(0).shrink(1);
        assertTrue(menu.acceptsClick(36, 0, ClickType.SWAP));
    }

    @Test
    public void effectsRoundTripWithoutShortTruncationOrMutatingTheCompanion() {
        var speed = new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 120_000, 235, true, false, true);
        var breathing = new MobEffectInstance(MobEffects.WATER_BREATHING, MobEffectInstance.INFINITE_DURATION);
        var expired = new MobEffectInstance(MobEffects.ABSORPTION, 0);
        long tick = 4_200_000_000L;
        var snapshot = new ForgeAnirufEffects(11, 84, tick, List.of(speed, breathing, expired));
        var data = new FriendlyByteBuf(Unpooled.buffer());
        try {
            snapshot.write(data);
            var received = new ForgeAnirufEffects(data);
            assertFalse(data.isReadable());
            assertTrue(received.matchesMenu(11, 84));
            assertFalse(received.matchesMenu(12, 84));
            assertFalse(received.matchesMenu(11, 85));
            var visible = received.at(tick + 20);
            assertEquals(2, visible.size());
            assertEquals(119_980, visible.get(0).getDuration());
            assertEquals(235, visible.get(0).getAmplifier());
            assertTrue(visible.get(0).isAmbient());
            assertFalse(visible.get(0).isVisible());
            assertTrue(visible.get(0).showIcon());
            assertThrows(UnsupportedOperationException.class, visible::clear);
            assertEquals(List.of(breathing), received.at(tick + 120_000));
            assertTrue(received.at(tick + 120_000).get(0).isInfiniteDuration());
            assertEquals(120_000, speed.getDuration());
        } finally {
            data.release();
        }
    }

    @Test
    public void onlyCountdownCanBePredictedWithoutResendingTheSnapshot() {
        var speed = MobEffects.MOVEMENT_SPEED;
        var effect = new MobEffectInstance(speed, 200);
        var snapshot = new ForgeAnirufEffects(1, 2, 50, List.of(effect));
        assertTrue(snapshot.matches(Map.of(speed, new MobEffectInstance(speed, 199)), 51));
        assertFalse(snapshot.matches(Map.of(speed, new MobEffectInstance(speed, 200)), 51));
        assertFalse(snapshot.matches(Map.of(speed, new MobEffectInstance(speed, 199, 1)), 51));
        assertFalse(snapshot.matches(Map.of(speed, new MobEffectInstance(speed, 199, 0, false, true, false)), 51));
        assertFalse(snapshot.matches(Map.of(), 51));
        var cleared = new ForgeAnirufEffects(1, 2, 52, List.of());
        assertTrue(cleared.at(52).isEmpty());
        assertFalse(cleared.matches(Map.of(speed, effect), 53));
    }
}
