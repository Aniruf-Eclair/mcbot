package mcbot.forge.aniruf.embodiment;

import io.netty.channel.embedded.EmbeddedChannel;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;

/** In-memory connection so a companion {@link ServerPlayer} can join without a real client. */
final class ForgeEmbodimentConnection extends Connection {
    private final EmbeddedChannel channel;
    final ForgeAnirufChunkTracking chunkTracking = new ForgeAnirufChunkTracking();
    private record PendingKnockback(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player,
            @InfoParam(ParamTag.VELOCITY) Vec3 velocity) {}
    private PendingKnockback pendingKnockback;

    ForgeEmbodimentConnection() {
        super(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(this);
    }

    @Override
    public void send(Packet<?> packet, PacketSendListener listener) {
        if (packet instanceof ClientboundPlayerPositionPacket) pendingKnockback = null;
        if (packet instanceof ClientboundSetEntityMotionPacket motion
                && getPacketListener() instanceof ServerGamePacketListenerImpl game
                && motion.getId() == game.player.getId()
                && game.player.hurtMarked) {
            pendingKnockback = new PendingKnockback(
                    game.player,
                    new Vec3(motion.getXa() / 8000.0, motion.getYa() / 8000.0, motion.getZa() / 8000.0));
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.INTENTION})
    boolean applyKnockback(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        PendingKnockback knockback = pendingKnockback;
        pendingKnockback = null;
        if (knockback == null || knockback.player() != player) return false;
        player.setDeltaMovement(knockback.velocity());
        return true;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    void closeChannel() {
        channel.finishAndReleaseAll();
    }
}