package mcbot.forge.entity.vision;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.entity.vision.domain.VisionCaptureParam;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Private eye and render target for just the extra world pass. The player's camera is never switched. */
public final class ForgeVisionCamera extends Camera {
    private static final ThreadLocal<RenderTarget> TARGET = new ThreadLocal<>();
    final PoseStack view = new PoseStack();
    final Matrix4f projection;
    final ForgeVisionImage image;
    final ForgeVisionIds ids = new ForgeVisionIds();

    ForgeVisionCamera(@InfoParam(ParamTag.GOAL) VisionCaptureParam param,
            @InfoParam(ParamTag.SUBJECT) Entity observer, float partialTick, float fov, float far) {
        setup(observer.level(), observer, false, false, partialTick);
        // The vanilla camera normally eases eye height across ticks. A one-shot camera starts at zero.
        setPosition(observer.getEyePosition(partialTick));
        view.mulPose(Axis.XP.rotationDegrees(getXRot()));
        view.mulPose(Axis.YP.rotationDegrees(getYRot() + 180));
        projection = new Matrix4f().setPerspective((float) Math.toRadians(fov),
                (float) param.getWidth() / param.getHeight(), 0.05f, far);
        image = new ForgeVisionImage(param, observer.level().getGameTime(), getPosition(), getYRot(), getXRot(),
                new Matrix4f(projection).mul(view.last().pose()));
    }

    public static RenderTarget target() {
        return TARGET.get();
    }

    static void renderTo(RenderTarget target, Runnable render) {
        TARGET.set(target);
        try {
            render.run();
        } finally {
            TARGET.remove();
        }
    }

    /** Called from vanilla's actual entity draw list after frustum and chunk culling. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public MultiBufferSource rendered(@InfoParam(ParamTag.SUBJECT) Entity entity, float partialTick,
            MultiBufferSource original) {
        if (entity == getEntity() || entity.isInvisible() || entity.isRemoved()) return original;
        // Client interpolation can move an entity even when getDeltaMovement() is zero.
        Vec3 velocity = entity.position().subtract(entity.xOld, entity.yOld, entity.zOld);
        var bounds = entity.getBoundingBox().move(velocity.scale(partialTick - 1)).move(getPosition().scale(-1));
        int id = image.sample(ForgeEntityRefs.entityRef(entity), BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(),
                bounds, entity.tickCount == 0 ? Vec3.ZERO : velocity);
        return id == 0 ? original : ids.track(id, original);
    }

    /** Implemented by the client mixin to isolate the main view's cached chunk list. */
    public interface FrustumScope {
        void mcbot$withFrustum(Frustum frustum, Runnable render);
    }
}
