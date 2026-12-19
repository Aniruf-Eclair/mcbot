package mcbot.forge.aniruf.embodiment;

import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodimentOutput;
import mcbot.platform.api.aniruf.embodiment.domain.AnirufEmbodimentResult;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.plugin.ysm.forge.YsmServerModelBootstrap;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RequiredArgsConstructor
public final class ForgeAnirufEmbodimentOutput implements AnirufEmbodimentOutput {
    private static final Logger LOG = LoggerFactory.getLogger(ForgeAnirufEmbodimentOutput.class);
    private final MinecraftServer server;

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    @Override
    public void onBound(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef body) {
        LOG.info("Aniruf session bound to companion embodiment {}", body.uuid());
        ForgeEntityRefs.resolvePlayer(server, body).ifPresent(YsmServerModelBootstrap::onAnirufEmbodimentBound);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    @Override
    public void onBindFailed(@InfoParam(ParamTag.RESULT) AnirufEmbodimentResult result) {
        LOG.warn("Companion embodiment not bound: {} ({})", result.getFailureCode(), result.getMessage());
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    @Override
    public void syncToViewer(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef body,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) PlayerRef viewer) {
        var players = server.getPlayerList();
        ServerPlayer companion = players.getPlayer(body.uuid());
        if (companion == null) return;
        syncTracking(companion, players.getPlayer(viewer.uuid()));
        YsmServerModelBootstrap.applyAnirufEmbodimentWithSync(companion);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    private static void syncTracking(@InfoParam(ParamTag.SUBJECT) ServerPlayer companion,
            @InfoParam(ParamTag.SUBJECT) ServerPlayer viewer) {
        if (viewer == null || viewer == companion || viewer.connection == null || companion.connection == null) return;
        viewer.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(companion)));
        ChunkMap chunkMap = companion.serverLevel().getChunkSource().chunkMap;
        ChunkMap.TrackedEntity tracked = chunkMap.entityMap.get(companion.getId());
        if (tracked != null) {
            tracked.updatePlayer(viewer);
        } else {
            LOG.warn("Companion entity id {} has no ChunkMap tracker entry; client may not see the body",
                    companion.getId());
        }
        companion.resetSentInfo();
    }
}
