package mcbot.forge.mixin.aniruf;

import com.mojang.blaze3d.pipeline.RenderTarget;
import mcbot.forge.entity.vision.ForgeVisionCamera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla rebinds the main target mid-pass, including after clearing its entity outline target. */
@Mixin(Minecraft.class)
abstract class VisionTargetMixin {
    @Inject(method = {"getMainRenderTarget", "m_91385_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void mcbot$visionTarget(CallbackInfoReturnable<RenderTarget> callback) {
        RenderTarget target = ForgeVisionCamera.target();
        if (target != null) callback.setReturnValue(target);
    }
}
