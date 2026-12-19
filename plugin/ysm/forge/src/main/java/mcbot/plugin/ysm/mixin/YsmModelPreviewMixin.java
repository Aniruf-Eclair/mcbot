package mcbot.plugin.ysm.mixin;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.plugin.ysm.YsmAnirufEmbodimentPicker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = {
        "com.elfmcys.yesstevemodel.O0o0oOO0OOO0O0OooOooOo0o",
        "com.elfmcys.yesstevemodel.client.gui.PlayerModelScreen"
}, remap = false)
abstract class YsmModelPreviewMixin {
    private static final String PREVIEW_ARGS = "(Lnet/minecraft/client/gui/GuiGraphics;IIF)V";
    private static final String NAMED_PREVIEW = "renderModelPreview" + PREVIEW_ARGS;
    private static final String OBFUSCATED_PREVIEW = "Oo0Oo0o00O00Oo0OOoOOoooo" + PREVIEW_ARGS;
    private static final String INVENTORY_SCREEN = "Lnet/minecraft/client/gui/screens/inventory/InventoryScreen;";
    private static final String RENDER_ARGS = "(Lnet/minecraft/client/gui/GuiGraphics;IIIFFLnet/minecraft/world/entity/LivingEntity;)V";

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    @Group(name = "mcbot$preview", min = 1, max = 1)
    @Redirect(method = {NAMED_PREVIEW, OBFUSCATED_PREVIEW}, at = @At(value = "INVOKE",
            target = INVENTORY_SCREEN + "renderEntityInInventoryFollowsMouse" + RENDER_ARGS), require = 0)
    private void mcbot$renderNamedPreview(GuiGraphics gui,
            @InfoParam(ParamTag.POSITION) int x,
            @InfoParam(ParamTag.POSITION) int y, int size,
            @InfoParam(ParamTag.POSITION) float mouseX,
            @InfoParam(ParamTag.POSITION) float mouseY,
                                         @InfoParam(ParamTag.SUBJECT) LivingEntity viewer) {
        mcbot$renderPreview(gui, x, y, size, mouseX, mouseY, viewer);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    @Group(name = "mcbot$preview", min = 1, max = 1)
    @Redirect(method = {NAMED_PREVIEW, OBFUSCATED_PREVIEW}, at = @At(value = "INVOKE",
            target = INVENTORY_SCREEN + "m_274545_" + RENDER_ARGS), require = 0)
    private void mcbot$renderObfuscatedPreview(GuiGraphics gui,
            @InfoParam(ParamTag.POSITION) int x,
            @InfoParam(ParamTag.POSITION) int y, int size,
            @InfoParam(ParamTag.POSITION) float mouseX,
            @InfoParam(ParamTag.POSITION) float mouseY,
                                              @InfoParam(ParamTag.SUBJECT) LivingEntity viewer) {
        mcbot$renderPreview(gui, x, y, size, mouseX, mouseY, viewer);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    @Unique
    private void mcbot$renderPreview(GuiGraphics gui,
            @InfoParam(ParamTag.POSITION) int x,
            @InfoParam(ParamTag.POSITION) int y, int size,
            @InfoParam(ParamTag.POSITION) float mouseX,
            @InfoParam(ParamTag.POSITION) float mouseY,
                                    @InfoParam(ParamTag.SUBJECT) LivingEntity viewer) {
        LivingEntity target = viewer instanceof Player player ? YsmAnirufEmbodimentPicker.previewPlayer(player) : viewer;
        if (target != null) InventoryScreen.renderEntityInInventoryFollowsMouse(gui, x, y, size, mouseX, mouseY, target);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    @Redirect(method = {NAMED_PREVIEW, OBFUSCATED_PREVIEW}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getCapability(Lnet/minecraftforge/common/capabilities/Capability;)Lnet/minecraftforge/common/util/LazyOptional;"), require = 1)
    private <T> LazyOptional<T> mcbot$previewModel(
            @InfoParam(ParamTag.SUBJECT) LocalPlayer viewer, Capability<T> capability) {
        var target = YsmAnirufEmbodimentPicker.previewPlayer(viewer);
        return target == null ? LazyOptional.empty() : target.getCapability(capability);
    }
}
