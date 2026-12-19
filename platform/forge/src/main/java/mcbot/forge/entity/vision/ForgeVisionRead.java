package mcbot.forge.entity.vision;

import java.util.function.Supplier;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.LookOrientation;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.hostile.ForgeHostileEntityCatalog;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.constant.VisionLimits;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.world.entities.WorldEntitiesRead;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import mcbot.forge.world.entities.ForgeWorldEntitiesRead;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;

public final class ForgeVisionRead implements VisionRead {
    private final Supplier<MinecraftServer> server;
    private final EntityRead entityRead;
    private final WorldRaycastRead worldRaycast;
    private final WorldEntitiesRead worldEntities;

    public ForgeVisionRead(
            Supplier<MinecraftServer> server,
            EntityRead entityRead,
            WorldRaycastRead worldRaycast,
            WorldEntitiesRead worldEntities) {
        this.server = server;
        this.entityRead = entityRead;
        this.worldRaycast = worldRaycast;
        this.worldEntities = worldEntities;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    @Override public boolean supportsBlockRaySlices() { return true; }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @Override
    public VisionQueryResult query(@InfoParam(ParamTag.GOAL) VisionQueryParam param) {
        validate(param);
        Entity observer = ForgeEntityRefs.resolve(server.get(), param.getObserver())
                .orElseThrow(() -> ForgeException.invalidState("Observer not found: " + param.getObserver().uuid()));
        EntityView view = entityRead.read(param.getObserver()).view().orElse(null);
        if (view == null && param.getYawOverride() == null && param.getPitchOverride() == null
                && param.getEyeOverride() == null) {
            throw ForgeException.invalidState("Observer has no EntityView; set yaw/pitch/eye overrides");
        }
        float yaw = param.getYawOverride() != null ? param.getYawOverride()
                : view != null ? view.yaw() : observer.getYRot();
        float pitch = param.getPitchOverride() != null ? param.getPitchOverride()
                : view != null ? view.pitch() : observer.getXRot();
        // The public entity snapshot rounds to tenths. Sub-block samples need the actual eye.
        var nativeEye = observer.getEyePosition();
        VecCoords eye = param.getEyeOverride() != null ? param.getEyeOverride()
                : new VecCoords(nativeEye.x, nativeEye.y, nativeEye.z);
        WorldEntitiesRead candidates = param.getCandidateLimit() != null && worldEntities instanceof ForgeWorldEntitiesRead nativeRead
                ? nativeRead::bounded : worldEntities;
        var result = new ForgeVisionSamples(param, eye, yaw, pitch, worldRaycast).query(candidates,
                ref -> ForgeEntityRefs.resolve(server.get(), ref)
                        .filter(e -> param.getMargin() == null || !e.isSpectator() && e.isAlive()
                                && !e.isInvisible())
                        .orElse(null), Entity::getBoundingBox,
                candidate -> observer instanceof LivingEntity living && living.isAlive()
                        ? ForgeHostileEntityCatalog.hostileToward(living, candidate) : null,
                LivingEntity.class::isInstance, (entity, detail) -> {
                    detail.setVelocity(displacement(entity));
                    if (!detail.isCentral()) return;
                    detail.setType(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
                    if (entity instanceof Mob mob) detail.setTargetingObserver(mob.getTarget() == observer);
                    if (entity instanceof LivingEntity living && observer instanceof LivingEntity self
                            && (param.getEntityRayBudget() == null || param.getEntityRayBudget().hasTime())) {
                        detail.setCombat(ForgeVisionCombat.read(living, self));
                    }
                    if (entity instanceof Player p) {
                        detail.setActivity(p.isUsingItem() ? "using_item" : p.swinging ? "swinging"
                                : p.isCrouching() ? "crouching" : p.isSprinting() ? "sprinting" : null);
                    }
                }, ForgeVisionRead::look);
        if (param.getMargin() != null) result.supplement().setObserverVelocity(displacement(observer));
        if (observer instanceof LivingEntity self && !result.supplement().getContacts().isEmpty()) {
            result.supplement().setObserverDefense(ForgeVisionCombat.defense(self));
        }
        return result;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static LookOrientation look(@InfoParam(ParamTag.SUBJECT) Entity entity) {
        if (!(entity instanceof LivingEntity living) || !living.isAlive()) return null;
        float yaw = living instanceof Player ? living.getYRot() : living.getYHeadRot();
        return LookOrientation.fromAngles(yaw, living.getXRot());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.MOVEMENT})
    private static VecCoords displacement(@InfoParam(ParamTag.SUBJECT) Entity entity) {
        return new VecCoords(entity.getX() - entity.xOld, entity.getY() - entity.yOld,
                entity.getZ() - entity.zOld);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    static void validate(@InfoParam(ParamTag.GOAL) VisionQueryParam param) {
        if (!(param.getMaxRange() > 0 && param.getMaxRange() <= VisionLimits.MAX_RANGE)) {
            throw ForgeException.invalidArgument("maxRange must be in (0, " + VisionLimits.MAX_RANGE + "]");
        }
        if (param.getMaxHits() < 0 || param.getMaxHits() > VisionLimits.MAX_ENTITY_HITS
                || param.getMaxBlockHits() != null && (param.getMaxBlockHits() < 0
                || param.getMaxBlockHits() > VisionLimits.MAX_BLOCK_HITS)) {
            throw ForgeException.invalidArgument("Invalid vision hit limits");
        }
        if (param.getBlockTarget() != null &&
                !param.getBlockTarget().dimensionKey().equals(param.getObserver().dimensionKey())) {
            throw ForgeException.invalidArgument("Block target must be in the observer dimension");
        }
        if (param.getCandidateLimit() != null && (param.getCandidateLimit() <= 0
                || param.getCandidateLimit() > VisionLimits.MAX_ENTITY_CANDIDATES)) {
            throw ForgeException.invalidArgument("Invalid entity candidate limit");
        }
        var margin = param.getMargin();
        if (margin != null && (!param.isCheckLineOfSight() || param.getHalfHorizontalFov() == null
                || !(margin.getHalfHorizontalFov() >= param.getHalfHorizontalFov()
                && margin.getHalfHorizontalFov() <= 180)
                || !(margin.getNearRadius() >= 0 && margin.getNearRadius() <= param.getMaxRange())
                || margin.getLimit() < 0 || margin.getLimit() > VisionLimits.MAX_ENTITY_HITS)) {
            throw ForgeException.invalidArgument("Invalid vision margin");
        }
        var slice = param.getBlockRaySlice();
        if (slice != null && (slice.getNextOffset() < 0 || slice.getLimit() < 0 || slice.isSupported())) {
            throw ForgeException.invalidArgument("Expected a fresh block ray slice with nonnegative offset and limit");
        }
        VecCoords eye = param.getEyeOverride();
        if (eye != null && !(Double.isFinite(eye.x()) && Double.isFinite(eye.y()) && Double.isFinite(eye.z()))) {
            throw ForgeException.invalidArgument("Eye coordinates must be finite");
        }
        if (param.getYawOverride() != null && !Float.isFinite(param.getYawOverride())
                || param.getPitchOverride() != null && !(Math.abs(param.getPitchOverride()) <= 90)
                || !validHalfAngle(param.getHalfHorizontalFov()) || !validHalfAngle(param.getHalfVerticalFov())) {
            throw ForgeException.invalidArgument("Invalid view angles. Pitch must be in [-90,90], half-angles in [0,180]");
        }
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static boolean validHalfAngle(@InfoParam(ParamTag.ORIENTATION) Float angle) {
        return angle == null || angle >= 0 && angle <= 180;
    }
}
