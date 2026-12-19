package mcbot.forge.aniruf.inventory.menu;

import static mcbot.aniruf.ui.AnirufBackpackPanel.*;
import static mcbot.aniruf.ui.AnirufMenuPanel.*;
import static org.junit.Assert.*;

import io.netty.buffer.Unpooled;
import mcbot.aniruf.ui.AnirufMenuLayout;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.junit.BeforeClass;
import org.junit.Test;

public class ForgeAnirufMenuScreenTest {
    @BeforeClass
    public static void registries() throws ReflectiveOperationException {
        ForgeAnirufMenuTest.registries();
    }

    @Test
    public void bothHitAreasResolveToOneAndTheSameNativeSlotAsSelectionChanges() {
        var inventory = new Inventory(null);
        var data = new FriendlyByteBuf(Unpooled.buffer());
        ForgeAnirufMenu menu;
        try {
            menu = ForgeAnirufMenu.TYPE.create(11, inventory, data.writeVarInt(84));
        } finally {
            data.release();
        }
        var screen = new ForgeAnirufMenuScreen(menu, inventory, Component.empty());
        screen.width = 320;
        screen.height = 240;
        for (int expanded : new int[]{0, 1, 0}) {
            menu.setData(ForgeAnirufMenuAccess.SIZE, expanded);
            screen.init();
            var layout = new AnirufMenuLayout(screen.width, screen.height, menu.expanded());
            for (int i = 0; i < COLUMNS; i++) {
                menu.setData(ForgeAnirufMenuAccess.SELECTED, i);
                inventory.selected = COLUMNS - 1 - i;
                var hand = hit(screen, layout, MAINHAND_LEFT, OFFHAND_TOP);
                var viewerHand = hit(screen, layout, PLAYER_PANEL_X + MAINHAND_LEFT, OFFHAND_TOP);
                assertSame(menu.getSlot(mainHandSlot(i)), hand);
                assertSame(hand, hit(screen, layout, GRID_LEFT + i * PITCH, HOTBAR_TOP));
                assertNotSame(hand, hit(screen, layout, OFFHAND_LEFT, OFFHAND_TOP));
                if (menu.expanded()) {
                    assertSame(inventory, viewerHand.container);
                    assertEquals(inventory.selected, viewerHand.getContainerSlot());
                    assertSame(viewerHand, hit(screen, layout, PLAYER_PANEL_X + GRID_LEFT + inventory.selected * PITCH, HOTBAR_TOP));
                } else {
                    assertNull(viewerHand);
                }
            }
            menu.setData(ForgeAnirufMenuAccess.SELECTED, -1);
            assertNull(hit(screen, layout, MAINHAND_LEFT, OFFHAND_TOP));
        }
    }

    private static Slot hit(ForgeAnirufMenuScreen screen, AnirufMenuLayout layout, int x, int y) {
        double mouseX = layout.menuX(layout.screenX(layout.left + x + 8));
        double mouseY = layout.menuY(layout.screenY(layout.top + y + 8));
        Slot match = null;
        for (var slot : screen.getMenu().slots) {
            if (slot.isActive() && screen.isHovering(slot.x, slot.y, 16, 16, mouseX, mouseY)) {
                assertNull(match);
                match = slot;
            }
        }
        return match;
    }
}
