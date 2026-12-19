package mcbot.plugin.ysm;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.plugin.ysm.forge.YsmBridge;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

@Mod.EventBusSubscriber(modid = YsmBridge.MOD_ID, value = Dist.CLIENT)
public final class YsmModelViews {
    private static final String PACKAGE = "com.elfmcys.yesstevemodel.";
    private static final int TARGET_SIZE = 768;
    private static final int MAX_PNG_BYTES = 384 * 1024;
    private static final float CAMERA_DISTANCE = 40;
    private static final float OVERVIEW_EXTENT = 16;
    private static Request pending;
    // BufferBuilder owns a native allocation and has no close method in Minecraft 1.20.1.
    private static MultiBufferSource.BufferSource renderBuffers;

    private YsmModelViews() {}

    /** Called on the client thread. An empty result means the current model could not be captured. */
    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.OBSERVATION})
    public static void request(
            @InfoParam(ParamTag.SUBJECT) UUID companion,
            @InfoParam(ParamTag.IDENTITY) String modelId,
            @InfoParam(ParamTag.IDENTITY) String textureId,
            @InfoParam(ParamTag.REFERENCE) String modelHash,
                               Consumer<List<byte[]>> completion) {
        var client = Minecraft.getInstance();
        if (client.level == null || pending != null || InstalledYsm.BINDING == null) {
            completion.accept(List.of());
            return;
        }
        pending = new Request(client.level, companion, modelId, textureId, modelHash,
                System.nanoTime() + TimeUnit.SECONDS.toNanos(8), completion);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    @SubscribeEvent
    public static void render(@InfoParam(ParamTag.EVIDENCE) TickEvent.RenderTickEvent event) {
        var request = pending;
        if (event.phase != TickEvent.Phase.START || request == null) return;
        var client = Minecraft.getInstance();
        List<byte[]> result = List.of();
        try {
            if (client.level == request.level() && System.nanoTime() < request.deadline()) {
                var companion = client.level.getPlayerByUUID(request.companion());
                if (companion == null || !companion.isAlive()) return;
                var binding = InstalledYsm.BINDING;
                if (!binding.matches(companion, request)) return;
                result = capture(binding, request);
            }
        } catch (ReflectiveOperationException | IOException | LinkageError | RuntimeException error) {
            LogUtils.getLogger().warn("Unable to capture the companion's YSM model views", error);
        }
        pending = null;
        request.completion().accept(result);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.OBSERVATION})
    private static List<byte[]> capture(Binding binding,
            @InfoParam(ParamTag.GOAL) Request request) throws ReflectiveOperationException, IOException {
        if (renderBuffers == null) renderBuffers = MultiBufferSource.immediate(new BufferBuilder(256 * 1024));
        var state = RenderState.capture();
        var modelView = RenderSystem.getModelViewStack();
        boolean wasPreview = (boolean) binding.isPreview().invoke(null);
        TextureTarget target = null;
        modelView.pushPose();
        try {
            var renderer = binding.renderer().invoke(null);
            var preview = binding.preview().newInstance();
            binding.initModel().invoke(preview, request.modelId(), request.textureId());
            binding.setPreview().invoke(null, true);
            modelView.setIdentity();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableScissor();
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(true, true, true, true);
            target = new TextureTarget(TARGET_SIZE, TARGET_SIZE, true, Minecraft.ON_OSX);
            target.setClearColor(0, 0, 0, 0);
            var images = new ArrayList<byte[]>(View.values().length);
            for (var view : View.values()) {
                images.add(renderView(binding, renderer, preview, view, renderBuffers, target));
            }
            return List.copyOf(images);
        } finally {
            try {
                if (target != null) target.destroyBuffers();
                binding.setPreview().invoke(null, wasPreview);
            } finally {
                modelView.popPose();
                RenderSystem.applyModelViewMatrix();
                state.restore();
            }
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static byte[] renderView(Binding binding, Object renderer, Object preview,
            @InfoParam(ParamTag.EVIDENCE) View view,
                                     MultiBufferSource.BufferSource buffers,
                                             @InfoParam(ParamTag.TARGET) TextureTarget target)
            throws ReflectiveOperationException, IOException {
        var pose = new PoseStack();
        pose.translate(0, 0, -CAMERA_DISTANCE);
        pose.mulPose(view.rotation());
        pose.translate(0, -0.85, 0);
        try (var overview = drawFrame(binding, renderer, preview, buffers, target, pose, 0, 0, OVERVIEW_EXTENT)) {
            var bounds = Bounds.of(overview);
            if (bounds == null || bounds.touchesEdge()) {
                throw new IOException("YSM preview cannot frame the " + view + " view");
            }
            // Fit the complete silhouette, including parts disconnected from the body's alpha bounds.
            float x = OVERVIEW_EXTENT * ((bounds.left() + bounds.right() + 1F) / TARGET_SIZE - 1F);
            float y = OVERVIEW_EXTENT * (1F - (bounds.top() + bounds.bottom() + 1F) / TARGET_SIZE);
            int diameter = bounds.diameter();
            float extent = OVERVIEW_EXTENT * (diameter + Math.max(8F, diameter * 0.15F)) / TARGET_SIZE;
            try (var closeup = drawFrame(binding, renderer, preview, buffers, target, pose, x, y, extent)) {
                var closeupBounds = Bounds.of(closeup);
                if (closeupBounds != null && !closeupBounds.touchesEdge()) return closeupBounds.encode(closeup);
            }
            return bounds.encode(overview);
        }
    }

    private static NativeImage drawFrame(Binding binding, Object renderer, Object preview,
                                         MultiBufferSource.BufferSource buffers, TextureTarget target, PoseStack pose,
                                         float x, float y, float extent) throws ReflectiveOperationException {
        RenderSystem.depthMask(true);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.setProjectionMatrix(new Matrix4f().ortho(x - extent, x + extent, y - extent, y + extent, 0.1F, 80),
                VertexSorting.ORTHOGRAPHIC_Z);
        try {
            binding.draw().invoke(renderer, preview, 0.0F, 0.0F, pose, buffers, LightTexture.FULL_BRIGHT);
        } finally {
            buffers.endBatch();
        }
        var frame = new NativeImage(TARGET_SIZE, TARGET_SIZE, false);
        try {
            RenderSystem.bindTexture(target.getColorTextureId());
            frame.downloadTexture(0, false);
            frame.flipY();
            return frame;
        } catch (RuntimeException | Error error) {
            frame.close();
            throw error;
        }
    }

    private enum View {
        FRONT(0, 0), BACK(0, 180), LEFT(0, -90), RIGHT(0, 90), TOP(90, 0), BOTTOM(-90, 0);

        private final float pitch;
        private final float yaw;

        View(@InfoParam(ParamTag.ORIENTATION) float pitch, @InfoParam(ParamTag.ORIENTATION) float yaw) {
            this.pitch = pitch;
            this.yaw = yaw;
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        Quaternionf rotation() {
            return Axis.XP.rotationDegrees(pitch).mul(Axis.YP.rotationDegrees(yaw));
        }
    }

    private record Bounds(int left, int top, int right, int bottom) {
        static Bounds of(NativeImage image) {
            int left = TARGET_SIZE, top = TARGET_SIZE, right = -1, bottom = -1;
            for (int y = 0; y < TARGET_SIZE; y++) {
                for (int x = 0; x < TARGET_SIZE; x++) {
                    if ((image.getPixelRGBA(x, y) >>> 24) == 0) continue;
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x);
                    bottom = Math.max(bottom, y);
                }
            }
            return right < 0 ? null : new Bounds(left, top, right, bottom);
        }

        boolean touchesEdge() {
            return left == 0 || top == 0 || right == TARGET_SIZE - 1 || bottom == TARGET_SIZE - 1;
        }

        int diameter() {
            return Math.max(right - left + 1, bottom - top + 1);
        }

        byte[] encode(NativeImage frame) throws IOException {
            int size = Math.min(TARGET_SIZE, diameter() + 24);
            int x = Math.max(0, Math.min(TARGET_SIZE - size, (left + right + 1 - size) / 2));
            int y = Math.max(0, Math.min(TARGET_SIZE - size, (top + bottom + 1 - size) / 2));
            int outputSize = Math.min(size, 384);
            for (;;) {
                try (var image = new NativeImage(outputSize, outputSize, false)) {
                    frame.resizeSubRectTo(x, y, size, size, image);
                    byte[] png = image.asByteArray();
                    if (png.length <= MAX_PNG_BYTES) return png;
                }
                if (outputSize <= 256) throw new IOException("YSM PNG exceeds the capture size limit");
                outputSize = 256;
            }
        }
    }

    private record Request(ClientLevel level,
            @InfoParam(ParamTag.SUBJECT) UUID companion,
            @InfoParam(ParamTag.IDENTITY) String modelId,
            @InfoParam(ParamTag.IDENTITY) String textureId,
            @InfoParam(ParamTag.REFERENCE) String modelHash,
                           long deadline, Consumer<List<byte[]>> completion) {}

    private static final class InstalledYsm {
        private static final Binding BINDING = bind();

        private static Binding bind() {
            var installed = ModList.get().getModContainerById("yes_steve_model").orElse(null);
            if (installed == null || !"2.6.5-forge+mc1.20.1".equals(installed.getModInfo().getVersion().toString())) return null;
            try {
                return Binding.load();
            } catch (ReflectiveOperationException | LinkageError error) {
                LogUtils.getLogger().warn("Unable to bind the OpenYSM model preview", error);
                return null;
            }
        }
    }

    private record Binding(Capability<?> playerCapability, Method modelActive, Method modelReady, Method tickModel, Method modelId,
                           Method currentTexture, Method modelAssembly, Method modelContext, Method localContext,
                           Method modelData, Method modelHash, Constructor<?> preview, Method initModel, Method renderer, Method draw,
                           Method isPreview, Method setPreview) {
        static Binding load() throws ReflectiveOperationException {
            var capability = ysmClass("capability.PlayerCapability");
            var preview = ysmClass("client.entity.PlayerPreviewEntity");
            var manager = ysmClass("client.ClientModelManager");
            var renderer = ysmClass("client.renderer.RendererManager").getMethod("getPlayerRenderer");
            var previewRenderer = ysmClass("client.renderer.ModelPreviewRenderer");
            var data = ysmClass("client.model.ModelAssembly").getMethod("getModelData");
            return new Binding(
                    (Capability<?>) ysmClass("capability.PlayerCapabilityProvider").getField("PLAYER_CAP").get(null),
                    capability.getMethod("isModelActive"), capability.getMethod("isModelReady"),
                    capability.getMethod("tickModel"), capability.getMethod("getModelId"), capability.getMethod("getCurrentTextureName"),
                    capability.getMethod("getModelAssembly"), manager.getMethod("getModelContext", String.class),
                    manager.getMethod("getLocalModelContext"), data, data.getReturnType().getMethod("getModelHash"), preview.getConstructor(),
                    preview.getMethod("initModelWithTexture", String.class, String.class), renderer,
                    renderer.getReturnType().getMethod("renderEntity", ysmClass("client.entity.LivingAnimatable"),
                            float.class, float.class, PoseStack.class, MultiBufferSource.class, int.class),
                    previewRenderer.getMethod("isPreview"), previewRenderer.getMethod("setPreviewMode", boolean.class));
        }

        boolean matches(Player player, Request request) throws ReflectiveOperationException {
            var capability = player.getCapability(playerCapability).orElse(null);
            if (capability == null || !(boolean) modelActive.invoke(capability)
                    || !request.modelId().equals(modelId.invoke(capability))) return false;
            tickModel.invoke(capability);
            boolean defaultModel = "default".equals(request.modelId());
            Object assembly = ((Optional<?>) modelContext.invoke(null, request.modelId())).orElse(null);
            if (assembly == null && defaultModel) assembly = localContext.invoke(null);
            return assembly != null && modelAssembly.invoke(capability) == assembly
                    && (defaultModel || (boolean) modelReady.invoke(capability))
                    && request.textureId().equals(currentTexture.invoke(capability))
                    && request.modelHash().equals(modelHash.invoke(modelData.invoke(assembly)));
        }

        private static Class<?> ysmClass(String name) throws ClassNotFoundException {
            return Class.forName(PACKAGE + name, false, YsmModelViews.class.getClassLoader());
        }
    }

    private record RenderState(int drawFramebuffer, int readFramebuffer, int[] viewport, int[] scissor,
                               boolean scissorEnabled, boolean depth, boolean depthMask, int depthFunction,
                               boolean blend, int blendSrcRgb, int blendDstRgb, int blendSrcAlpha, int blendDstAlpha,
                               boolean cull, boolean[] colorMask, float[] clear, double clearDepth, int packAlignment,
                               int textureUnit, int[] textures, int[] shaderTextures, ShaderInstance shader, float[] shaderColor,
                               Matrix4f projection, VertexSorting sorting) {
        static RenderState capture() {
            int[] viewport = new int[4];
            int[] scissor = new int[4];
            float[] clear = new float[4];
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissor);
            GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clear);
            var mask = java.nio.ByteBuffer.allocateDirect(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            var color = new boolean[]{mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0};
            int textureUnit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            var textures = new int[12];
            var shaderTextures = new int[12];
            for (int i = 0; i < shaderTextures.length; i++) {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + i);
                textures[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                shaderTextures[i] = RenderSystem.getShaderTexture(i);
            }
            RenderSystem.activeTexture(textureUnit);
            return new RenderState(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),
                    GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), viewport, scissor,
                    GL11.glIsEnabled(GL11.GL_SCISSOR_TEST), GL11.glIsEnabled(GL11.GL_DEPTH_TEST),
                    GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK), GL11.glGetInteger(GL11.GL_DEPTH_FUNC),
                    GL11.glIsEnabled(GL11.GL_BLEND), GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),
                    GL11.glGetInteger(GL14.GL_BLEND_DST_RGB), GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),
                    GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA), GL11.glIsEnabled(GL11.GL_CULL_FACE),
                    color, clear, GL11.glGetDouble(GL11.GL_DEPTH_CLEAR_VALUE), GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT),
                    textureUnit, textures, shaderTextures, RenderSystem.getShader(),
                    RenderSystem.getShaderColor().clone(), new Matrix4f(RenderSystem.getProjectionMatrix()), RenderSystem.getVertexSorting());
        }

        void restore() {
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFramebuffer);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            RenderSystem.enableScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
            if (!scissorEnabled) RenderSystem.disableScissor();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.depthMask(depthMask);
            RenderSystem.depthFunc(depthFunction);
            RenderSystem.blendFuncSeparate(blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha);
            RenderSystem.colorMask(colorMask[0], colorMask[1], colorMask[2], colorMask[3]);
            GlStateManager._clearColor(clear[0], clear[1], clear[2], clear[3]);
            GlStateManager._clearDepth(clearDepth);
            GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, packAlignment);
            for (int i = 0; i < shaderTextures.length; i++) {
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + i);
                RenderSystem.bindTexture(textures[i]);
                RenderSystem.setShaderTexture(i, shaderTextures[i]);
            }
            RenderSystem.activeTexture(textureUnit);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
            RenderSystem.setProjectionMatrix(projection, sorting);
        }
    }
}
