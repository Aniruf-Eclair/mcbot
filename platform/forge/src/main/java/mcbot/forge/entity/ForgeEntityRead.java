package mcbot.forge.entity;

import java.util.Optional;
import java.util.function.Supplier;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.EntityVitals;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Samples full {@link EntitySnapshot} rows from native entities.
 *
 * <p>{@code view} is empty for entities without meaningful facing (items, projectiles, markers,
 * experience orbs, lightning, and similar). Players and most living mobs receive yaw, pitch, and
 * eye position; optional body/head yaw when they differ materially from entity yaw.
 */
public final class ForgeEntityRead implements EntityRead {
    private final Supplier<MinecraftServer> server;

    public ForgeEntityRead(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    @Override
    public EntitySnapshot read(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef entity) {
        Entity nativeEntity = ForgeEntityRefs.resolve(server.get(), entity)
                .orElseThrow(() -> new IllegalStateException("Entity not found: " + entity.uuid()));
        return snapshot(entity, nativeEntity);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    static EntitySnapshot snapshot(@InfoParam(ParamTag.REFERENCE) EntityRef ref,
            @InfoParam(ParamTag.SUBJECT) Entity nativeEntity) {
        var pos = nativeEntity.position();
        var delta = nativeEntity.getDeltaMovement();
        var blockPos = nativeEntity.blockPosition();
        EntityPlacement placement = new EntityPlacement(
                VecCoords.of(pos.x, pos.y, pos.z),
                new Coords(blockPos.getX(), blockPos.getY(), blockPos.getZ()),
                nativeEntity.level().getGameTime(),
                nativeEntity.tickCount);
        EntityIdentity identity = new EntityIdentity(
                nativeEntity.getUUID(),
                nativeEntity.getName().getString(),
                BuiltInRegistries.ENTITY_TYPE.getKey(nativeEntity.getType()).toString());
        EntityKinematics kinematics = new EntityKinematics(
                VecCoords.of(delta.x, delta.y, delta.z),
                nativeEntity.onGround(),
                nativeEntity.isInWater(),
                nativeEntity.isInLava(),
                horizontalCollision(nativeEntity));
        Optional<EntityView> view = sampleView(nativeEntity);
        Optional<EntityVitals> vitals = nativeEntity instanceof LivingEntity living
                ? Optional.of(new EntityVitals(living.getHealth(), living.getMaxHealth()))
                : Optional.empty();
        return new EntitySnapshot(
                ref,
                nativeEntity.isAlive(),
                placement,
                identity,
                kinematics,
                view,
                vitals);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    private static Boolean horizontalCollision(@InfoParam(ParamTag.SUBJECT) Entity entity) {
        if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()
                || living.isPassenger() || living.isSleeping() || living.noPhysics
                || !living.isControlledByLocalInstance()) return null;
        return living.horizontalCollision;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    private static Optional<EntityView> sampleView(@InfoParam(ParamTag.SUBJECT) Entity entity) {
        if (!(entity instanceof LivingEntity living)) {
            return Optional.empty();
        }
        var eye = living.getEyePosition();
        float yaw = living.getYRot();
        float pitch = living.getXRot();
        Optional<Float> bodyYaw = bodyYawIfDistinct(living, yaw);
        Optional<Float> headYaw = headYawIfDistinct(living, yaw);
        return Optional.of(new EntityView(
                yaw,
                pitch,
                VecCoords.of(eye.x, eye.y, eye.z),
                bodyYaw,
                headYaw));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    private static Optional<Float> bodyYawIfDistinct(
            @InfoParam(ParamTag.SUBJECT) LivingEntity living, float entityYaw) {
        float body = living.yBodyRot;
        return Math.abs(wrapDegrees(body - entityYaw)) > 0.5f ? Optional.of(body) : Optional.empty();
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    private static Optional<Float> headYawIfDistinct(
            @InfoParam(ParamTag.SUBJECT) LivingEntity living, float entityYaw) {
        float head = living.yHeadRot;
        return Math.abs(wrapDegrees(head - entityYaw)) > 0.5f ? Optional.of(head) : Optional.empty();
    }

    private static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360.0f;
        if (wrapped >= 180.0f) wrapped -= 360.0f;
        if (wrapped < -180.0f) wrapped += 360.0f;
        return wrapped;
    }
}
