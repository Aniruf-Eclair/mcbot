package mcbot.forge.aniruf;

import java.util.function.Supplier;
import mcbot.aniruf.chunk.AnirufViewChunks;
import mcbot.aniruf.chunk.domain.ChunkView;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.embodiment.ForgeAnirufEmbodiment;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.world.chunk.ForgeWorldChunkAccess;
import mcbot.aniruf.perception.chunk.VisionChunkDemand;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.world.chunk.WorldChunkAccess;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import net.minecraft.server.MinecraftServer;

/** Sample after movement. Each binding owns its requests in the level in which they were issued. */
public final class ForgeAnirufViewChunks implements AutoCloseable {
    private final VisionChunkDemand demand;
    private AnirufRef owner;
    private AnirufViewChunks chunks;
    private boolean closed;

    public ForgeAnirufViewChunks(WorldRaycastRead raycast) {
        demand = new VisionChunkDemand(raycast);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public void tick(MinecraftServer server, @InfoParam(ParamTag.REFERENCE) AnirufRef binding) {
        if (closed) return;
        var players = server.getPlayerList();
        var player = binding == null ? null : players.getPlayer(binding.uuid());
        if (!ForgeAnirufEmbodiment.isCompanion(player) || !player.isAlive() || player.isSpectator()
                || !binding.dimensionKey().equals(ForgeEntityRefs.dimensionKey(player.level()))
                || player.serverLevel().getEntity(binding.uuid()) != player) {
            reset();
            return;
        }
        var eye = player.getEyePosition();
        tick(server.getTickCount(), new ChunkView(binding, new VecCoords(eye.x, eye.y, eye.z),
                player.getYRot(), player.getXRot(), players.getViewDistance()),
                () -> new ForgeWorldChunkAccess(player.serverLevel()));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void tick(@InfoParam(ParamTag.TIMESTAMP) long tick,
            @InfoParam(ParamTag.EVIDENCE) ChunkView view, Supplier<WorldChunkAccess> access) {
        if (closed) return;
        if (owner != view.getBinding()) {
            reset();
            chunks = new AnirufViewChunks(access.get(), demand);
            owner = view.getBinding();
        }
        chunks.tick(tick, view);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    private void reset() {
        if (chunks != null) chunks.close();
        chunks = null;
        owner = null;
    }

    @Override
    public void close() {
        closed = true;
        reset();
    }
}
