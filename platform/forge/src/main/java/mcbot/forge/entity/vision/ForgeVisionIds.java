package mcbot.forge.entity.vision;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * Copy textured quads as they are emitted. No second call to an entity renderer, no change to
 * glowing/team state. Replay with the vanilla alpha-tested outline shader, but only where the
 * mesh matches the final world depth. Vanilla glowing outlines by themselves see through walls.
 */
final class ForgeVisionIds {
    private final Map<RenderType, FloatArrayList> batches = new LinkedHashMap<>();
    private int vertices;
    private boolean overflow;

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    MultiBufferSource track(@InfoParam(ParamTag.IDENTITY) int id, MultiBufferSource source) {
        return type -> {
            VertexConsumer normal = source.getBuffer(type);
            RenderType outline = type.outline().orElse(null);
            if (overflow || outline == null || type.mode() != VertexFormat.Mode.QUADS
                    || outline.format() != DefaultVertexFormat.POSITION_COLOR_TEX) return normal;
            var batch = batches.computeIfAbsent(outline, ignored -> new FloatArrayList());
            return VertexMultiConsumer.create(new Copy(batch, id), normal);
        };
    }

    /** Color has already been copied. Reuse its attachment, keeping depth untouched. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    int[] read(RenderTarget target) {
        if (overflow || batches.isEmpty() || Minecraft.getInstance().levelRenderer.entityTarget() == null
                || GameRenderer.getRendertypeOutlineShader() == null) return null;
        var previous = RenderSystem.getShaderColor().clone();
        var shader = RenderSystem.getShader();
        boolean dither = GL11.glIsEnabled(GL11.GL_DITHER);
        var buffer = new BufferBuilder(8192);
        try {
            RenderSystem.setShaderColor(1, 1, 1, 1);
            GL11.glDisable(GL11.GL_DITHER);
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[4]);
            for (var entry : batches.entrySet()) {
                var type = entry.getKey();
                var batch = entry.getValue();
                if (batch.isEmpty()) continue;
                if (batch.size() % 24 != 0) return null;
                buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
                for (int i = 0; i < batch.size(); i += 6) {
                    int id = (int) batch.getFloat(i + 5);
                    buffer.vertex(batch.getFloat(i), batch.getFloat(i + 1), batch.getFloat(i + 2))
                            .color(173, id >>> 8, id & 255, 255)
                            .uv(batch.getFloat(i + 3), batch.getFloat(i + 4)).endVertex();
                }
                try {
                    type.setupRenderState();
                    target.bindWrite(true);
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthFunc(GL11.GL_EQUAL);
                    RenderSystem.depthMask(false);
                    BufferUploader.drawWithShader(buffer.end());
                } finally {
                    type.clearRenderState();
                    target.bindWrite(true);
                }
            }
            int[] pixels = new int[target.width * target.height];
            GL11.glReadPixels(0, 0, target.width, target.height, GL12.GL_BGRA,
                    GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
            return pixels;
        } finally {
            if (dither) GL11.glEnable(GL11.GL_DITHER);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.setShaderColor(previous[0], previous[1], previous[2], previous[3]);
            RenderSystem.setShader(() -> shader);
        }
    }

    @RequiredArgsConstructor
    private final class Copy implements VertexConsumer {
        private final FloatArrayList batch;
        @InfoParam(ParamTag.IDENTITY)
        private final int id;
        private float x, y, z, u, v;

        @Override public VertexConsumer vertex(double x, double y, double z) {
            this.x = (float) x;
            this.y = (float) y;
            this.z = (float) z;
            return this;
        }

        @Override public VertexConsumer uv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override public void endVertex() {
            // Bound retained mesh data even for custom models. An incomplete pass cannot own pixels.
            if (++vertices > 524288) {
                overflow = true;
                return;
            }
            batch.add(x);
            batch.add(y);
            batch.add(z);
            batch.add(u);
            batch.add(v);
            batch.add(id);
        }

        @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void defaultColor(int r, int g, int b, int a) {}
        @Override public void unsetDefaultColor() {}
    }
}
