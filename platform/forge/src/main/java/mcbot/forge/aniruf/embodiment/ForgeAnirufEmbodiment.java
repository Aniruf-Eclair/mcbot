package mcbot.forge.aniruf.embodiment;

import com.mojang.authlib.GameProfile;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodiment;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentFailureCode;
import mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentParam;
import mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentResult;
import mcbot.platform.api.entity.EntityRef;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

public final class ForgeAnirufEmbodiment implements AnirufEmbodiment {
    private final Supplier<MinecraftServer> server;
    private volatile ForgeEmbodimentConnection connection;

    /** Distinguishes the local body from real players and other fake connections. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    public static boolean isCompanion(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        return player != null && AnirufEmbodimentIdentity.EMBODIMENT_UUID.equals(player.getUUID())
                && player.connection != null && player.connection.connection instanceof ForgeEmbodimentConnection;
    }

    public ForgeAnirufEmbodiment(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.OBSERVATION})
    @Override
    public Optional<EntityRef> resolvedBody() {
        return resolvedBody(AnirufEmbodimentIdentity.EMBODIMENT_UUID, AnirufEmbodimentIdentity.EMBODIMENT_PROFILE_NAME);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.OBSERVATION})
    private Optional<EntityRef> resolvedBody(
            @InfoParam(ParamTag.IDENTITY) UUID profileUuid, String ignoredProfileName) {
        MinecraftServer minecraft = server.get();
        if (minecraft == null) return Optional.empty();
        ServerPlayer player = minecraft.getPlayerList().getPlayer(profileUuid);
        if (player == null) return Optional.empty();
        return Optional.of(ForgeEntityRefs.entityRef(player));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public AnirufEmbodimentResult ensurePresent(@InfoParam(ParamTag.GOAL) AnirufEmbodimentParam param) {
        Objects.requireNonNull(param, "param");
        MinecraftServer minecraft = server.get();
        if (minecraft == null) {
            return AnirufEmbodimentResult.fail(AnirufEmbodimentFailureCode.SPAWN_FAILED, "No MinecraftServer");
        }
        if (!minecraft.isSameThread()) {
            return AnirufEmbodimentResult.fail(
                    AnirufEmbodimentFailureCode.NOT_SERVER_THREAD, "ensurePresent must run on the server thread");
        }

        UUID profileUuid = param.effectiveProfileUuid();
        ServerPlayer online = minecraft.getPlayerList().getPlayer(profileUuid);
        if (online != null) {
            return normalizeLoadedCompanion(minecraft, online);
        }

        ServerLevel level = ForgeEntityRefs.level(minecraft, param.effectiveDimensionKey());
        if (level == null) {
            return AnirufEmbodimentResult.fail(
                    AnirufEmbodimentFailureCode.UNKNOWN_DIMENSION, "Unknown dimension: " + param.effectiveDimensionKey());
        }

        try {
            connection = new ForgeEmbodimentConnection();
            var profile = new GameProfile(profileUuid, param.effectiveProfileName());
            ServerPlayer player = new ServerPlayer(minecraft, level, profile);
            minecraft.getPlayerList().placeNewPlayer(connection, player);
            player.setGameMode(GameType.SURVIVAL);
            player.setMaxUpStep(0.6F);

            boolean hasSavedPlayer = ForgeAnirufEmbodimentPlayerData.hasSavedPlayer(minecraft, profileUuid);
            ServerPlayer anchor = firstOtherPlayer(minecraft, profileUuid);
            if (anchor != null && !hasSavedPlayer) {
                spawnNearAnchor(player, anchor);
            }

            return normalizeLoadedCompanion(minecraft, player);
        } catch (RuntimeException ex) {
            teardownConnection();
            return AnirufEmbodimentResult.fail(
                    AnirufEmbodimentFailureCode.SPAWN_FAILED, ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public AnirufEmbodimentResult respawn() {
        MinecraftServer minecraft = server.get();
        if (minecraft == null) {
            return AnirufEmbodimentResult.fail(AnirufEmbodimentFailureCode.RESPAWN_FAILED, "No MinecraftServer");
        }
        if (!minecraft.isSameThread()) {
            return AnirufEmbodimentResult.fail(
                    AnirufEmbodimentFailureCode.NOT_SERVER_THREAD, "respawn must run on the server thread");
        }
        ServerPlayer player = minecraft.getPlayerList().getPlayer(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
        if (player == null || !needsFullRespawn(player)) {
            return AnirufEmbodimentResult.fail(
                    AnirufEmbodimentFailureCode.NOT_DEAD, "Companion is not dead or dying");
        }
        return respawnPlayer(minecraft, player);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private static AnirufEmbodimentResult normalizeLoadedCompanion(MinecraftServer minecraft,
            @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        if (needsFullRespawn(player)) {
            return respawnPlayer(minecraft, player);
        }
        if (needsStalePoseOrDeathNbt(player)) {
            resetLoadedCompanionState(player);
        } else if (player.getHealth() <= 0f) {
            resetLoadedCompanionState(player);
        }
        return AnirufEmbodimentResult.ok(ForgeEntityRefs.entityRef(player));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private static boolean needsFullRespawn(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        return player.isDeadOrDying() || player.getHealth() <= 0f;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private static boolean needsStalePoseOrDeathNbt(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        return player.deathTime > 0
                || player.hurtTime > 0
                || player.getHealth() < player.getMaxHealth() && player.getPose() != Pose.STANDING
                || player.getPose() != Pose.STANDING;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private static AnirufEmbodimentResult respawnPlayer(MinecraftServer minecraft,
            @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        try {
            ServerPlayer replacement = minecraft.getPlayerList().respawn(player, false);
            if (replacement == null) {
                return AnirufEmbodimentResult.fail(
                        AnirufEmbodimentFailureCode.RESPAWN_FAILED, "PlayerList.respawn returned null");
            }
            bindRespawnedPlayer(replacement);
            resetLoadedCompanionState(replacement);
            replacement.setMaxUpStep(0.6F);
            return AnirufEmbodimentResult.ok(ForgeEntityRefs.entityRef(replacement));
        } catch (RuntimeException ex) {
            return AnirufEmbodimentResult.fail(
                    AnirufEmbodimentFailureCode.RESPAWN_FAILED,
                    ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private static void bindRespawnedPlayer(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        if (player.connection != null) {
            player.connection.player = player;
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private static void resetLoadedCompanionState(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        player.setForcedPose(null);
        player.setPose(Pose.STANDING);
        if (player.getHealth() <= 0f) {
            player.setHealth(player.getMaxHealth());
        } else if (player.deathTime > 0) {
            player.setHealth(player.getMaxHealth());
        }
        player.deathTime = 0;
        player.hurtTime = 0;
        player.hurtDuration = 0;
        player.setDeltaMovement(Vec3.ZERO);
        player.setSprinting(false);
        player.setSwimming(false);
        player.resetSentInfo();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    @Override
    public void release() {
        MinecraftServer minecraft = server.get();
        if (minecraft == null) return;
        if (!minecraft.isSameThread()) {
            minecraft.execute(this::releaseOnServerThread);
            return;
        }
        releaseOnServerThread();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private void releaseOnServerThread() {
        MinecraftServer minecraft = server.get();
        if (minecraft == null) return;
        ServerPlayer player = minecraft.getPlayerList().getPlayer(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
        if (player != null) {
            minecraft.getPlayerList().remove(player);
        }
        teardownConnection();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private void teardownConnection() {
        ForgeEmbodimentConnection conn = connection;
        connection = null;
        if (conn != null) {
            conn.closeChannel();
        }
    }

    /** Drains pending knockback from the in-memory connection; called each server tick for the companion. */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.INTENTION})
    boolean applyCompanionKnockback(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        ForgeEmbodimentConnection conn = connection;
        if (conn == null) return false;
        return conn.applyKnockback(player);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    ForgeEmbodimentConnection embodimentConnection() {
        return connection;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private static ServerPlayer firstOtherPlayer(MinecraftServer server,
            @InfoParam(ParamTag.IDENTITY) UUID companionUuid) {
        return server.getPlayerList().getPlayers().stream()
                .filter(player -> !companionUuid.equals(player.getUUID()))
                .findFirst()
                .orElse(null);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private static void spawnNearAnchor(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player,
            @InfoParam(ParamTag.TARGET) ServerPlayer anchor) {
        Vec3 direction = Vec3.directionFromRotation(0, anchor.getYRot());
        Vec3 spawn = anchor.position().add(direction.scale(2));
        var box = anchor.getBoundingBox().move(spawn.subtract(anchor.position()));
        if (!anchor.level().noCollision(anchor, box) || anchor.level().noCollision(anchor, box.move(0, -0.15, 0))) {
            spawn = anchor.position();
        }
        player.teleportTo(anchor.serverLevel(), spawn.x, spawn.y, spawn.z, anchor.getYRot() + 180, 0);
        player.setYHeadRot(player.getYRot());
    }
}