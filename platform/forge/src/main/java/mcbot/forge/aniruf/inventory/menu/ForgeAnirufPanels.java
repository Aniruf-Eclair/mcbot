package mcbot.forge.aniruf.inventory.menu;

import java.util.List;
import mcbot.aniruf.ui.AnirufHotbarDrag;
import mcbot.aniruf.ui.AnirufMenuLayout;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

import static mcbot.aniruf.ui.AnirufBackpackPanel.OFFHAND_LEFT;
import static mcbot.aniruf.ui.AnirufBackpackPanel.OFFHAND_TOP;
import static mcbot.aniruf.ui.AnirufMenuPanel.*;
import static net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.INVENTORY_LOCATION;

/** Common artwork for both inventories. Native menu slots render the actual inventory items. */
final class ForgeAnirufPanels {
    private static final ResourceLocation ICONS = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/gui/icons.png");
    private static final int TEXT = 0x404040;
    private final ForgeAnirufMenuScreen screen;
    private final Minecraft client;
    private final ForgeAnirufMenu menu;
    private final AnirufMenuLayout layout;

    ForgeAnirufPanels(ForgeAnirufMenuScreen screen, AnirufMenuLayout layout) {
        this.screen = screen;
        this.client = screen.getMinecraft();
        this.menu = screen.getMenu();
        this.layout = layout;
    }

    void background(GuiGraphics gui, int mouseX, int mouseY, boolean dragging) {
        var companion = client.level == null ? null : client.level.getEntity(menu.companionId());
        panel(gui, layout.left, mouseX, mouseY, companion instanceof LivingEntity body ? body : null);
        int selected = screen.selected(false);
        if (!dragging && mainHandSlot(selected) >= 0) {
            selectionFrame(gui, layout.left + AnirufHotbarDrag.left(selected), layout.top + AnirufHotbarDrag.TOP);
        }
        if (layout.expanded) panel(gui, layout.left + PLAYER_PANEL_X, mouseX, mouseY, client.player);
    }

    private void panel(GuiGraphics gui, int x, int mouseX, int mouseY, LivingEntity model) {
        int y = layout.top;
        gui.blit(INVENTORY_LOCATION, x, y, 0, 0, WIDTH, HEIGHT);
        // Stretch a clean strip from the active resource pack across the crafting area.
        gui.blit(INVENTORY_LOCATION, x + 95, y + 14, 76, 43, 78, 14, 15, 43, 256, 256);
        gui.blit(INVENTORY_LOCATION, x + MAINHAND_LEFT - 1, y + OFFHAND_TOP - 1,
                OFFHAND_LEFT - 1, OFFHAND_TOP - 1, 18, 18);
        selectionFrame(gui, x + MAINHAND_LEFT - 2, y + OFFHAND_TOP - 2);
        if (model == null) return;
        // Forge 1.20 scissors use screen coordinates independently of the drawing pose.
        gui.enableScissor(layout.screenX(x + 26), layout.screenY(y + 8),
                layout.screenX(x + 75), layout.screenY(y + 78));
        try {
            InventoryScreen.renderEntityInInventoryFollowsMouse(gui, x + 51, y + 75, 30,
                    x + 51 - mouseX, y + 25 - mouseY, model);
        } finally {
            gui.disableScissor();
        }
    }

    static void selectionFrame(GuiGraphics gui, int x, int y) {
        gui.blit(AbstractWidget.WIDGETS_LOCATION, x, y, AnirufHotbarDrag.SIZE, AnirufHotbarDrag.SIZE,
                0, 22, 24, 24, 256, 256);
    }

    void labels(GuiGraphics gui, int mouseX, int mouseY, boolean showHover) {
        labels(gui, mouseX, mouseY, showHover, false);
        if (layout.expanded) {
            gui.pose().pushPose();
            gui.pose().translate(PLAYER_PANEL_X, 0, 0);
            labels(gui, mouseX, mouseY, showHover, true);
            gui.pose().popPose();
        }
    }

    private void labels(GuiGraphics gui, int mouseX, int mouseY, boolean showHover, boolean viewer) {
        var font = client.font;
        var name = viewer ? client.player.getDisplayName() : screen.getTitle();
        gui.drawString(font, font.plainSubstrByWidth(name.getString(), SETTINGS_LEFT - STATUS_LEFT - 2),
                STATUS_LEFT, 8, TEXT, false);
        int x = mouseX - layout.left - (viewer ? PLAYER_PANEL_X : 0);
        int y = mouseY - layout.top;
        int hover = showHover && x >= STATUS_LEFT && x < SETTINGS_LEFT - 1 && y >= STATUS_TOP
                ? (y - STATUS_TOP) / STATUS_PITCH : -1;
        meter(gui, 0, hover, "生命", status(viewer, ForgeAnirufMenuAccess.HEALTH),
                status(viewer, ForgeAnirufMenuAccess.MAX_HEALTH), 52, 0, 0xFFEE4747);
        meter(gui, 1, hover, "盔甲", status(viewer, ForgeAnirufMenuAccess.ARMOR), 20, 34, 9, 0xFFDFE8F0);
        foodMeter(gui, viewer, hover);
        meter(gui, 3, hover, "氧气", status(viewer, ForgeAnirufMenuAccess.AIR),
                status(viewer, ForgeAnirufMenuAccess.MAX_AIR), 16, 18, 0xFF50C4F5);

        int selected = screen.selected(viewer);
        if (mainHandSlot(selected) < 0) return;
        screen.renderMainHand(gui, viewer, selected);
        gui.drawString(font, "主手 " + (selected + 1), MAINHAND_LEFT + 21, OFFHAND_TOP + 4, TEXT, false);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    private int status(boolean viewer, int key) {
        return viewer ? ForgeAnirufMenuAccess.status(client.player, key) : menu.status(key);
    }

    private void meter(GuiGraphics gui, int row, int hover, String label, int value, int maximum,
                       int u, int v, int color) {
        value = Math.max(0, value);
        drawMeter(gui, row, u, v, color, meterWidth(value, maximum), Integer.toString(value));
        if (row == hover) {
            var tooltip = Component.literal(label + " " + value + " / " + maximum);
            screen.setTooltipForNextRenderPass(List.of(tooltip.getVisualOrderText()));
        }
    }

    private void foodMeter(GuiGraphics gui, boolean viewer, int hover) {
        int food = menu.food(viewer);
        int saturation = menu.saturationTenths(viewer);
        int y = drawMeter(gui, 2, 52, 27, 0xFFEA8826, meterWidth(food, FOOD_MAX), foodReading(food, saturation));
        // Leave a stripe of solid orange visible even when both levels match.
        if (saturation > 0) {
            gui.fill(METER_LEFT, y + 2, METER_LEFT + saturationWidth(saturation), y + 6, 0xAAFFF9BD);
        }
        if (hover == 2) {
            screen.setTooltipForNextRenderPass(List.of(
                    Component.literal("饥饿值 " + food + " / " + FOOD_MAX).getVisualOrderText(),
                    Component.literal("饱和度 " + saturation / 10f + " / " + FOOD_MAX).getVisualOrderText()));
        }
    }

    private int drawMeter(GuiGraphics gui, int row, int u, int v, int color, int width, String reading) {
        int y = STATUS_TOP + row * STATUS_PITCH;
        if (row == 0 || row == 2) gui.blit(ICONS, STATUS_LEFT, y, 16, v, 9, 9);
        gui.blit(ICONS, STATUS_LEFT, y, u, v, 9, 9);
        int x = METER_LEFT;
        int end = x + width;
        gui.fill(x - 1, y + 1, x + METER_WIDTH + 1, y + 8, 0xFF383838);
        gui.fill(x, y + 2, x + METER_WIDTH, y + 7, 0xFF616161);
        gui.fill(x, y + 2, end, y + 7, color);
        gui.fill(x, y + 2, end, y + 3, 0x55FFFFFF);
        float scale = readingScale(client.font.width(reading));
        gui.pose().pushPose();
        gui.pose().translate(READING_LEFT, y + 2, 0);
        gui.pose().scale(scale, scale, 1);
        gui.drawString(client.font, reading, 0, 0, TEXT, false);
        gui.pose().popPose();
        return y;
    }
}
