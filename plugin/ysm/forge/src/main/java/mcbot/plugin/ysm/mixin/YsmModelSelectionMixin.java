package mcbot.plugin.ysm.mixin;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.plugin.ysm.YsmAnirufEmbodimentPicker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {
        "com.elfmcys.yesstevemodel.o0o0oO0O0oo00o000000OOOO",
        "com.elfmcys.yesstevemodel.OoO000oOOOoO00OoOoOOo0OO",
        "com.elfmcys.yesstevemodel.client.gui.button.ModelButton",
        "com.elfmcys.yesstevemodel.client.gui.button.TextureButton"
}, remap = false)
abstract class YsmModelSelectionMixin implements YsmAnirufEmbodimentPicker.SelectionHook {
    // Both native buttons resolve the viewer's capability before invoking this selection callback.
    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    @Inject(method = {
            "Oo0Oo0o00O00Oo0OOoOOoooo(Lcom/elfmcys/yesstevemodel/o0OOO0o0o0OOo000oO00o00O;)V",
            "lambda$onPress$1(Lcom/elfmcys/yesstevemodel/capability/PlayerCapability;)V"
    }, at = @At("HEAD"), require = 1, cancellable = true)
    private void mcbot$applyToCompanion(CallbackInfo callback) {
        if (YsmAnirufEmbodimentPicker.applySelection(this)) callback.cancel();
    }
}
