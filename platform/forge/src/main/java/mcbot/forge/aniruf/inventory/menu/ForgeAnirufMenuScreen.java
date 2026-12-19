package mcbot.forge.aniruf.inventory.menu;

import java.util.function.Consumer;
import mcbot.aniruf.ui.AnirufHotbarDrag;
import mcbot.aniruf.ui.AnirufMenuLayout;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import static mcbot.aniruf.ui.AnirufBackpackPanel.HOTBAR_TOP;
import static mcbot.aniruf.ui.AnirufBackpackPanel.OFFHAND_TOP;
import static mcbot.aniruf.ui.AnirufMenuPanel.*;

@Mod.EventBusSubscriber(modid = "mcbot", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForgeAnirufMenuScreen extends AbstractContainerScreen<ForgeAnirufMenu> {
    private static Consumer<ForgeAnirufMenu> openSettings;
    @InfoParam(ParamTag.SUBJECT)
    private final Inventory inventory;
    private Button settings;
    private Button toggle;
    private AnirufMenuLayout layout;
    private ForgeAnirufPanels panels;
    private AnirufHotbarDrag drag;
    private int consumedButton = -1;
    private int quickCraftButton;
    private boolean hoveringHand;

    ForgeAnirufMenuScreen(ForgeAnirufMenu menu, @InfoParam(ParamTag.SUBJECT) Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.inventory = inventory;
        imageHeight = HEIGHT;
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(ForgeAnirufMenu.TYPE, ForgeAnirufMenuScreen::new));
    }

    /** Client setup supplies the navigation action. The receiving server checks live authority again. */
    public static void installSettings(Consumer<ForgeAnirufMenu> action) {
        openSettings = action;
    }

    @Override
    protected void init() {
        super.init();
        consumedButton = -1;
        settings = addRenderableWidget(new Button(0, 0, SETTINGS_SIZE, SETTINGS_SIZE,
                Component.literal(SETTINGS), button -> {
                    if (canConfigure() && canNavigate()) openSettings.accept(menu);
                }, message -> message.get()) {
            @Override
            public void renderString(GuiGraphics gui, Font font, int color) {
                for (int dy = 4; dy <= 8; dy += 2) {
                    gui.fill(getX() + 3, getY() + dy, getX() + 9, getY() + dy + 1, color);
                }
            }
        });
        settings.setTooltip(Tooltip.create(settings.getMessage()));
        toggle = addRenderableWidget(new Button(0, 0, SETTINGS_SIZE, SETTINGS_SIZE,
                Component.literal(EXPAND), button -> sendButton(layout.expanded
                        ? ForgeAnirufMenu.COLLAPSE_INVENTORY : ForgeAnirufMenu.EXPAND_INVENTORY), message -> message.get()) {
            @Override
            public void renderString(GuiGraphics gui, Font font, int color) {
                gui.fill(getX() + 3, getY() + 5, getX() + 9, getY() + 7, color);
                if (!layout.expanded) gui.fill(getX() + 5, getY() + 3, getX() + 7, getY() + 9, color);
            }
        });
        positionPanels();
        containerTick();
    }

    private void positionPanels() {
        layout = new AnirufMenuLayout(width, height, menu.expanded());
        panels = new ForgeAnirufPanels(this, layout);
        imageWidth = layout.width;
        leftPos = layout.left;
        topPos = layout.top;
        settings.setPosition(leftPos + SETTINGS_LEFT, topPos + SETTINGS_TOP);
        toggle.setPosition(leftPos + SETTINGS_LEFT, topPos + TOGGLE_TOP);
        toggle.setMessage(Component.literal(layout.expanded ? COLLAPSE : EXPAND));
        toggle.setTooltip(Tooltip.create(toggle.getMessage()));
        drag = null;
        hoveredSlot = null;
        isQuickCrafting = false;
        quickCraftSlots.clear();
        clearDraggingState();
    }

    private boolean canConfigure() {
        return openSettings != null && menu.status(ForgeAnirufMenuAccess.SETTINGS) != 0;
    }

    private boolean canNavigate() {
        return drag == null && !isQuickCrafting && menu.getCarried().isEmpty() && layout.expanded == menu.expanded();
    }

    private void sendButton(int index) {
        if (canNavigate() && minecraft.gameMode != null && menu.acceptsButton(index)) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, index);
        }
    }

    @Override
    protected void containerTick() {
        settings.visible = canConfigure();
        toggle.active = canNavigate();
        settings.active = settings.visible && toggle.active;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    int selected(boolean viewer) {
        return viewer ? inventory.selected : menu.status(ForgeAnirufMenuAccess.SELECTED);
    }

    @Override
    protected boolean isHovering(int x, int y, int width, int height, double mouseX, double mouseY) {
        // Vanilla uses this hit test for hover, press, drag and release. Keep its Slot identity
        // so visiting the hand and its hotbar cell adds only one entry to quickCraftSlots.
        return super.isHovering(x, y, width, height, mouseX, mouseY)
                || y == HOTBAR_TOP && layout.mirrorsSlot(x, y, selected(x >= PLAYER_PANEL_X), mouseX, mouseY);
    }

    @Override
    public int getSlotColor(int index) {
        // Draw the highlight once at the pointer.
        return hoveringHand ? 0 : super.getSlotColor(index);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        if (layout.expanded != menu.expanded()) positionPanels();
        renderBackground(gui);
        int x = Mth.floor(layout.menuX(mouseX));
        int y = Mth.floor(layout.menuY(mouseY));
        gui.pose().pushPose();
        gui.pose().translate(leftPos * (1 - layout.scale), topPos * (1 - layout.scale), 0);
        gui.pose().scale(layout.scale, layout.scale, 1);
        hoveringHand = layout.overMirror(x, y, false) || layout.overMirror(x, y, true);
        super.render(gui, x, y, partialTick);
        hoveringHand = false;
        ForgeAnirufEffectStrip.render(this, gui, x, y, drag == null && menu.getCarried().isEmpty());
        if (drag != null) {
            gui.pose().translate(0, 0, 400);
            ForgeAnirufPanels.selectionFrame(gui, drag.frameLeft(x), drag.frameTop(y));
        }
        gui.pose().popPose();
        if (drag == null && menu.getCarried().isEmpty()) renderTooltip(gui, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics gui, float partialTick, int mouseX, int mouseY) {
        panels.background(gui, mouseX, mouseY, drag != null);
    }

    @Override
    protected void renderLabels(GuiGraphics gui, int mouseX, int mouseY) {
        panels.labels(gui, mouseX, mouseY, drag == null && menu.getCarried().isEmpty());
    }

    void renderMainHand(GuiGraphics gui, boolean viewer, int selected) {
        int index = viewer ? menu.findSlot(inventory, selected).orElse(-1) : mainHandSlot(selected);
        if (index < 0) return;
        var slot = menu.getSlot(index);
        ItemStack stack = slot.getItem();
        String count = null;
        if (isQuickCrafting && quickCraftSlots.contains(slot) && !menu.getCarried().isEmpty()) {
            // As in the native hotbar, the cursor alone represents a single drag target.
            if (quickCraftSlots.size() == 1) return;
            var carried = menu.getCarried();
            int limit = Math.min(carried.getMaxStackSize(), slot.getMaxStackSize(carried));
            int total = stack.getCount()
                    + AbstractContainerMenu.getQuickCraftPlaceCount(quickCraftSlots, quickCraftButton, carried);
            stack = carried.copyWithCount(Math.min(total, limit));
            if (total > limit) count = ChatFormatting.YELLOW.toString() + limit;
            gui.fill(MAINHAND_LEFT, OFFHAND_TOP, MAINHAND_LEFT + 16, OFFHAND_TOP + 16, super.getSlotColor(slot.index));
        }
        gui.renderItem(stack, MAINHAND_LEFT, OFFHAND_TOP, slot.x + slot.y * imageWidth);
        gui.renderItemDecorations(font, stack, MAINHAND_LEFT, OFFHAND_TOP, count);
        if (hoveringHand && hoveredSlot == slot && drag == null) {
            renderSlotHighlight(gui, MAINHAND_LEFT, OFFHAND_TOP, 0, super.getSlotColor(slot.index));
        }
    }

    @Override
    protected void renderTooltip(GuiGraphics gui, int mouseX, int mouseY) {
        int x = Mth.floor(layout.menuX(mouseX));
        int y = Mth.floor(layout.menuY(mouseY));
        if (!hasShiftDown() && AnirufHotbarDrag.onFrame(selected(false), x - leftPos, y - topPos)) {
            gui.renderTooltip(font, Component.literal(SWITCH_HAND), mouseX, mouseY);
        } else {
            super.renderTooltip(gui, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (drag != null || consumedButton >= 0) return true;
        double x = layout.menuX(mouseX);
        double y = layout.menuY(mouseY);
        if (button == 0 && !hasShiftDown() && canNavigate()) {
            drag = AnirufHotbarDrag.begin(selected(false), Mth.floor(x) - leftPos, Mth.floor(y) - topPos);
            if (drag != null) return true;
        }
        // Swallow the matching release even if the server moves the panels before mouse-up.
        if (layout.overActions(x, y)) {
            consumedButton = button;
            settings.mouseClicked(x, y, button);
            toggle.mouseClicked(x, y, button);
            return true;
        }
        if (layout.expanded != menu.expanded() || minecraft.options.keyPickItem.matchesMouse(button)) {
            consumedButton = button;
            return true;
        }
        boolean crafting = isQuickCrafting;
        boolean handled = super.mouseClicked(x, y, button);
        if (!crafting && isQuickCrafting) quickCraftButton = button;
        return handled;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return drag != null || consumedButton >= 0 || layout.expanded != menu.expanded()
                || super.mouseDragged(layout.menuX(mouseX), layout.menuY(mouseY), button,
                dx / layout.scale, dy / layout.scale);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (consumedButton >= 0) {
            if (button == consumedButton) consumedButton = -1;
            return true;
        }
        double x = layout.menuX(mouseX);
        double y = layout.menuY(mouseY);
        if (drag == null) return layout.expanded != menu.expanded() || super.mouseReleased(x, y, button);
        if (button != 0) return true;
        int target = drag.destination(selected(false), Mth.floor(x) - leftPos, Mth.floor(y) - topPos);
        drag = null;
        if (target >= 0) sendButton(target);
        return true;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.INTERACTION, MethodTag.INTENTION})
    @Override
    protected void slotClicked(@InfoParam(ParamTag.TYPE) Slot slot, int index, int button,
            @InfoParam(ParamTag.TYPE) ClickType type) {
        if (drag == null && consumedButton < 0 && layout.expanded == menu.expanded()
                && menu.acceptsClick(slot == null ? index : slot.index, button, type)) {
            super.slotClicked(slot, index, button, type);
        }
    }
}
