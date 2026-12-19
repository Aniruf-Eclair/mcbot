package mcbot.forge.mixin.aniruf;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.forge.server.ForgeServerIdleWindow;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.20.1 Mojmap and SRG. Vanilla drains runAllTasks before entering this managed wait. */
@Mixin(MinecraftServer.class)
abstract class ServerIdleMixin {
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    @Inject(method = {"waitUntilNextTick", "m_130012_"}, remap = false, at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;managedBlock(Ljava/util/function/BooleanSupplier;)V"),
            @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;m_18701_(Ljava/util/function/BooleanSupplier;)V")
    })
    private void mcbot$beforeWait(CallbackInfo callback) {
        var server = (MinecraftServer) (Object) this;
        var context = ForgePlatformContext.getOrNull();
        if (context != null && context.isActiveFor(server)) {
            ForgeServerIdleWindow.dispatch(server, context.idle());
        }
    }
}
