package mcbot.forge.aniruf.embodiment;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.forge.aniruf.motion.ForgeAnirufMovementBridge;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Per-tick gravity, knockback, fall damage, and chunk tracking for the fake-client companion. */
public final class ForgeAnirufEmbodimentPhysicsTick {
    private ForgeAnirufEmbodimentPhysicsTick() {}

    /**
     * Runs at {@link net.minecraftforge.event.TickEvent.ServerTickEvent} END, after connection ticks,
     * so {@link ServerPlayer#doTick()} is not undone on the next {@link ServerGamePacketListenerImpl#tick()}.
     */
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    public static void onServerTickEnd(MinecraftServer server) {
        ForgePlatformContext ctx = ForgePlatformContext.getOrNull();
        if (ctx == null) return;
        if (!(ctx.anirufEmbodiment() instanceof ForgeAnirufEmbodiment embodiment)) return;

        ServerPlayer player = server.getPlayerList().getPlayer(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
        if (player == null || player.connection == null
                || !(player.connection.connection instanceof ForgeEmbodimentConnection connection)) return;

        Vec3 tickStart = player.position();
        embodiment.applyCompanionKnockback(player);

        ForgeAnirufMovementBridge movementBridge = ctx.anirufMovementBridge();
        if (movementBridge != null) {
            movementBridge.applyBeforeDoTick(player);
        }

        if (player.isAlive() && !player.isSpectator()) {
            player.doTick();
        }
        if (player.connection != null) {
            player.connection.resetPosition();
        }

        ForgeAnirufEmbodimentServerPhysics.checkFallDamage(player, tickStart);
        connection.chunkTracking.update(player, server.getTickCount());
    }
}