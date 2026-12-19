package mcbot.forge.aniruf.inventory.menu;

import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraftforge.client.ForgeHooksClient;

import static mcbot.aniruf.ui.AnirufMenuPanel.PLAYER_PANEL_X;
import static mcbot.aniruf.ui.AnirufMenuPanel.WIDTH;
import static net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.INVENTORY_LOCATION;

/** Vanilla's effect screen always reads the viewer. This strip reads only the open companion menu. */
final class ForgeAnirufEffectStrip {
    private ForgeAnirufEffectStrip() {}

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    static void render(ForgeAnirufMenuScreen screen, GuiGraphics gui,
            @InfoParam(ParamTag.POSITION) int mouseX,
            @InfoParam(ParamTag.POSITION) int mouseY, boolean showHover) {
        boolean expanded = screen.getMenu().expanded();
        int left = screen.getGuiLeft() + WIDTH + 2;
        int space = expanded ? PLAYER_PANEL_X - WIDTH - 4 : screen.width - left;
        if (space < 32) return;
        var active = screen.getMenu().effects();
        if (active.isEmpty()) return;
        var effects = active.stream()
                .filter(MobEffectInstance::showIcon)
                .filter(ForgeHooksClient::shouldRenderEffect)
                .sorted().toList();
        if (effects.isEmpty()) return;
        var event = ForgeHooksClient.onScreenPotionSize(screen, space, space < 120, left);
        if (event.isCanceled()) return;

        int x = expanded ? left : event.getHorizontalOffset();
        int top = screen.getGuiTop();
        int spacing = effects.size() <= 5 ? 33 : Math.max(1, 132 / (effects.size() - 1));
        boolean compact = expanded || event.isCompact();
        // Stack the backplates first so dense lists do not paint over the previous row's text.
        for (int i = 0; i < effects.size(); i++) {
            gui.blit(INVENTORY_LOCATION, x, top + i * spacing, 0, compact ? 198 : 166, compact ? 32 : 120, 32);
        }
        var client = screen.getMinecraft();
        MobEffectInstance hovered = null;
        for (int i = 0; i < effects.size(); i++) {
            var effect = effects.get(i);
            int y = top + i * spacing;
            var icon = client.getMobEffectTextures().get(effect.getEffect());
            gui.blit(x + (compact ? 7 : 6), y + 7, 0, 18, 18, icon);
            if (!compact) {
                gui.drawString(client.font, name(effect), x + 28, y + 6, 0xFFFFFF);
                gui.drawString(client.font, MobEffectUtil.formatDuration(effect, 1f), x + 28, y + 16, 0x7F7F7F);
            } else if (mouseX >= x && mouseX < x + 32 && mouseY >= y && mouseY < y + 32) {
                hovered = effect;
            }
        }
        if (showHover && hovered != null) {
            screen.setTooltipForNextRenderPass(List.of(name(hovered).getVisualOrderText(),
                    MobEffectUtil.formatDuration(hovered, 1f).getVisualOrderText()));
        }
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    private static Component name(MobEffectInstance effect) {
        var name = effect.getEffect().getDisplayName().copy();
        int level = effect.getAmplifier() + 1;
        if (level > 1) {
            name.append(" ").append(level <= 10 ? Component.translatable("enchantment.level." + level)
                    : Component.literal(Integer.toString(level)));
        }
        return name;
    }
}
