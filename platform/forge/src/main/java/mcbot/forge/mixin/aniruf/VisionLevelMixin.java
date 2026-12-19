package mcbot.forge.mixin.aniruf;

import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.vision.ForgeVisionCamera;
import mcbot.forge.exception.ForgeException;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reuse compiled terrain without scheduling player chunk updates from the temporary observer. */
@Mixin(LevelRenderer.class)
abstract class VisionLevelMixin implements ForgeVisionCamera.FrustumScope {
    @Shadow(aliases = "f_172938_", remap = false) private Frustum cullingFrustum;
    @Shadow(aliases = "f_109442_", remap = false) private Frustum capturedFrustum;
    @Shadow(aliases = "f_194297_", remap = false) @Final private ObjectArrayList<Object> renderChunksInFrustum;

    @Shadow(aliases = "m_194354_", remap = false)
    private void applyFrustum(Frustum frustum) {
        throw new AssertionError();
    }

    @Override
    public void mcbot$withFrustum(Frustum frustum, Runnable render) {
        if (capturedFrustum != null) throw ForgeException.invalidState("Debug frustum is frozen");
        Frustum previous = cullingFrustum;
        var chunks = renderChunksInFrustum.clone();
        try {
            cullingFrustum = frustum;
            applyFrustum(frustum);
            render.run();
        } finally {
            cullingFrustum = previous;
            renderChunksInFrustum.clear();
            renderChunksInFrustum.addAll(chunks);
        }
    }

    @Inject(method = {"setupRender", "m_194338_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void mcbot$skipCameraUpdate(Camera camera, Frustum frustum, boolean frozen, boolean spectator,
            CallbackInfo callback) {
        if (camera instanceof ForgeVisionCamera) callback.cancel();
    }

    @Inject(method = {"compileChunks", "m_194370_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void mcbot$reuseCompiledChunks(Camera camera, CallbackInfo callback) {
        if (camera instanceof ForgeVisionCamera) callback.cancel();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @ModifyVariable(method = {"renderEntity", "m_109517_"}, at = @At("HEAD"), argsOnly = true,
            ordinal = 0, remap = false)
    private MultiBufferSource mcbot$entityBuffers(MultiBufferSource buffers, @InfoParam(ParamTag.SUBJECT) Entity entity,
            double x, double y, double z, float partialTick, PoseStack pose, MultiBufferSource original) {
        if (Minecraft.getInstance().getEntityRenderDispatcher().camera instanceof ForgeVisionCamera camera) {
            return camera.rendered(entity, partialTick, buffers);
        }
        return buffers;
    }
}
