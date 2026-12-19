package mcbot.forge.aniruf.motion;

import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.ForgeAnirufBoundPlayers;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;
import mcbot.platform.api.aniruf.motion.constant.AnirufMotionDefaults;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookResult;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/**
 * Forge R0 motion port for bound aniruf players.
 *
 * <p><strong>Locomotion movement intent:</strong> vanilla travel reads private {@code xxa}/{@code zza} on the client
 * and server paths; without a mixin/accessor, R0 applies a one-tick horizontal {@code setDeltaMovement} step derived
 * from forward/strafe relative to current {@code yRot}. This approximates WASD but does not run full {@code
 * LivingEntity#travel} input simulation; callers should invoke each server tick for sustained motion.
 */
public final class ForgeAnirufMotionAccess implements AnirufMotionAccess {
    private static final double SPRINT_SPEED_FACTOR = 1.3;
    private static final double SNEAK_SPEED_FACTOR = 0.3;

    private final Supplier<MinecraftServer> server;
    private final AnirufSession anirufSession;

    public ForgeAnirufMotionAccess(Supplier<MinecraftServer> server, AnirufSession anirufSession) {
        this.server = server;
        this.anirufSession = anirufSession;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public AnirufLocomotionResult applyLocomotion(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufLocomotionParam param) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        AnirufLocomotionResult result = new AnirufLocomotionResult();
        if (player.isSpectator()) {
            result.setSprinting(player.isSprinting());
            result.setSneaking(player.isShiftKeyDown());
            result.setMovementApplied(false);
            return result;
        }
        Boolean sprint = param.getSprint();
        if (sprint != null) {
            player.setSprinting(sprint);
        }
        Boolean sneak = param.getSneak();
        if (sneak != null) {
            player.setShiftKeyDown(sneak);
        }
        result.setSprinting(player.isSprinting());
        result.setSneaking(player.isShiftKeyDown());

        double forward = clampIntent(param.getForward());
        double strafe = clampIntent(param.getStrafe());
        boolean movementApplied = forward != 0.0 || strafe != 0.0;
        if (movementApplied) {
            applyHorizontalIntent(player, forward, strafe);
        }
        result.setMovementApplied(movementApplied);
        return result;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public AnirufJumpResult jump(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufJumpParam param) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        AnirufJumpResult result = new AnirufJumpResult();
        if (player.isSpectator()) {
            result.setJumped(false);
            return result;
        }
        boolean onGround = player.onGround();
        if (onGround) {
            player.jumpFromGround();
        }
        result.setJumped(onGround);
        return result;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public AnirufLookResult look(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufLookParam param) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        float yaw = param.getYaw();
        float pitch = param.getPitch();
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.setYHeadRot(yaw);
        AnirufLookResult result = new AnirufLookResult();
        result.setYaw(player.getYRot());
        result.setPitch(player.getXRot());
        return result;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public AnirufBodyTurnResult turnBody(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufBodyTurnParam param) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        float bodyYaw = param.getBodyYaw();
        player.setYBodyRot(bodyYaw);
        player.yBodyRotO = bodyYaw;
        AnirufBodyTurnResult result = new AnirufBodyTurnResult();
        result.setBodyYaw(player.yBodyRot);
        return result;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    private static double clampIntent(double value) {
        if (value > AnirufMotionDefaults.FORWARD_STRAFE_INTENT_MAX) {
            return AnirufMotionDefaults.FORWARD_STRAFE_INTENT_MAX;
        }
        if (value < AnirufMotionDefaults.FORWARD_STRAFE_INTENT_MIN) {
            return AnirufMotionDefaults.FORWARD_STRAFE_INTENT_MIN;
        }
        return value;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.INTENTION})
    private static void applyHorizontalIntent(
            @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player,
            @InfoParam(ParamTag.DIRECTION) double forward,
            @InfoParam(ParamTag.DIRECTION) double strafe) {
        float yawRad = (float) Math.toRadians(player.getYRot());
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);
        double moveX = -sin * forward + cos * strafe;
        double moveZ = cos * forward + sin * strafe;
        double lengthSq = moveX * moveX + moveZ * moveZ;
        if (lengthSq < 1.0E-8) {
            return;
        }
        double invLen = 1.0 / Math.sqrt(lengthSq);
        moveX *= invLen;
        moveZ *= invLen;

        double speed =
                player.getAttributeValue(Attributes.MOVEMENT_SPEED) * AnirufMotionDefaults.LOCOMOTION_DELTA_SPEED_FACTOR;
        if (player.isSprinting()) {
            speed *= SPRINT_SPEED_FACTOR;
        }
        if (player.isShiftKeyDown()) {
            speed *= SNEAK_SPEED_FACTOR;
        }
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(new Vec3(moveX * speed, motion.y, moveZ * speed));
    }
}