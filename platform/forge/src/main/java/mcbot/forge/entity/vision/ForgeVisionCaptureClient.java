package mcbot.forge.entity.vision;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.entity.vision.domain.VisionCaptureParam;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/** Run before the normal player world pass, never recursively during entity rendering. */
@Mod.EventBusSubscriber(modid = "mcbot", value = Dist.CLIENT)
public final class ForgeVisionCaptureClient {
    private ForgeVisionCaptureClient() {}

    @SubscribeEvent
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static void beforeFrame(@InfoParam(ParamTag.SAMPLE_TICK) TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        var context = ForgePlatformContext.getOrNull();
        if (context == null || !(context.visionCapture() instanceof ForgeVisionCapture capture)) return;
        capture.renderNext(param -> {
            var game = Minecraft.getInstance();
            if (!context.isActiveFor(game.getSingleplayerServer()) || game.level == null || game.player == null
                    || !param.getObserver().dimensionKey().equals(ForgeEntityRefs.dimensionKey(game.level))) {
                throw ForgeException.invalidState("Observer dimension is not loaded in this client");
            }
            for (Entity observer : game.level.entitiesForRendering()) {
                if (param.getObserver().uuid().equals(observer.getUUID()) && !observer.isRemoved()) {
                    var resources = game.getVanillaPackResources();
                    capture.prepareEncoder(() -> {
                        ImageIO.getImageWritersByFormatName("png").hasNext();
                        ForgeVisionNames.chinese(resources);
                    });
                    return readback(game, param, observer, event.renderTickTime);
                }
            }
            throw ForgeException.invalidState("Observer is not tracked by this client");
        });
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static Supplier<VisionCaptureResult> readback(Minecraft game,
            @InfoParam(ParamTag.GOAL) VisionCaptureParam param,
            @InfoParam(ParamTag.SUBJECT) Entity observer, float partialTick) {
        int width = param.getWidth(), height = param.getHeight();
        if (Math.max(width, height) > RenderSystem.maxSupportedTextureSize()) {
            throw ForgeException.invalidArgument("Screenshot exceeds the GPU texture limit");
        }
        if (!(game.levelRenderer instanceof ForgeVisionCamera.FrustumScope scope)
                || game.gameRenderer.getDepthFar() <= 0 || !game.levelRenderer.isChunkCompiled(observer.blockPosition())) {
            throw ForgeException.invalidState("Observer terrain or renderer is not ready");
        }
        if (game.levelRenderer.getTranslucentTarget() != null) {
            // Fabulous uses its own window-sized post chain referencing the player's original FBO.
            throw ForgeException.invalidState("Screenshot requires Fast or Fancy graphics");
        }
        var camera = new ForgeVisionCamera(param, observer, partialTick,
                game.options.fov().get(), game.gameRenderer.getDepthFar());
        var frustum = new Frustum(camera.view.last().pose(), camera.projection);
        var eye = camera.getPosition();
        frustum.prepare(eye.x, eye.y, eye.z);
        var main = game.getMainRenderTarget();
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        var inverse = new Matrix3f(RenderSystem.getInverseViewRotationMatrix());
        var dispatcher = game.getEntityRenderDispatcher();
        var blocks = game.getBlockEntityRenderDispatcher();
        var previousCamera = dispatcher.camera;
        var previousBlockCamera = blocks.camera;
        var previousEntity = dispatcher.crosshairPickEntity;
        var previousHit = blocks.cameraHitResult;
        var target = new RenderTarget(true) {
            @Override
            public void bindWrite(boolean setViewport) {
                // Vanilla clears its window-sized outline target between terrain and entities,
                // then rebinds the main target with false. Our frame has its own dimensions.
                super.bindWrite(true);
            }
        };
        var model = RenderSystem.getModelViewStack();
        var previousPose = model.last();
        model.pushPose();
        game.getProfiler().push("mcbot_vision");
        try {
            model.setIdentity();
            RenderSystem.applyModelViewMatrix();
            target.resize(width, height, Minecraft.ON_OSX);
            target.bindWrite(true);
            game.gameRenderer.resetProjectionMatrix(camera.projection);
            RenderSystem.setInverseViewRotationMatrix(new Matrix3f(camera.view.last().normal()).invert());
            ForgeVisionCamera.renderTo(target, () -> scope.mcbot$withFrustum(frustum, () -> {
                if (game.getMainRenderTarget() != target) {
                    throw ForgeException.invalidState("Offscreen target is unavailable");
                }
                game.levelRenderer.renderLevel(camera.view, partialTick, System.nanoTime(), false, camera,
                        game.gameRenderer, game.gameRenderer.lightTexture(), camera.projection);
            }));
            target.bindWrite(true);
            int alignment = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
            try {
                GL11.glReadPixels(0, 0, width, height, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, camera.image.color);
                camera.image.ids = camera.ids.read(target);
                if (camera.image.ids == null) {
                    camera.image.depth = new float[width * height];
                    GL11.glReadPixels(0, 0, width, height, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, camera.image.depth);
                }
            } finally {
                GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, alignment);
            }
            ForgeVisionItemIcons.attach(param.getInventoryOverlay());
            var server = game.getSingleplayerServer();
            var image = camera.image;
            var vanilla = game.getVanillaPackResources();
            return () -> image.encode(visible -> ForgeVisionThreats.check(server, param.getObserver(), visible),
                    ForgeVisionNames.chinese(vanilla));
        } finally {
            game.getProfiler().pop();
            dispatcher.prepare(game.level, previousCamera == null ? game.gameRenderer.getMainCamera() : previousCamera,
                    previousEntity);
            dispatcher.camera = previousCamera;
            blocks.prepare(game.level, previousBlockCamera, previousHit);
            while (model.last() != previousPose && !model.clear()) model.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            RenderSystem.setInverseViewRotationMatrix(inverse);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            target.destroyBuffers();
            main.bindWrite(true);
        }
    }
}
