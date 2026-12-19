package mcbot.forge.aniruf.embodiment;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;

/** Server-thread state for one fake connection, including player replacements after respawn. */
final class ForgeAnirufChunkTracking {
    private static final int IDLE_REFRESH_TICKS = 20;
    private ServerPlayer body;
    private ServerLevel level;
    private Entity vehicle;
    private Entity camera;
    private boolean spectator;
    private boolean ignored;
    private Vec3 lastPosition;
    private SectionPos trackedSection;
    private int lastTick;

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    void update(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player, @InfoParam(ParamTag.TIMESTAMP) int tick) {
        ServerLevel current = player.serverLevel();
        boolean skip = player.isSpectator()
                && !current.getGameRules().getBoolean(GameRules.RULE_SPECTATORSGENERATECHUNKS);
        boolean changed = body != player || level != current || vehicle != player.getVehicle()
                || trackedSection != player.getLastSectionPos() || camera != player.getCamera()
                || spectator != player.isSpectator() || ignored != skip;
        if (player.isRemoved() || !advance(tick, player.position(), changed)) return;

        body = player;
        level = current;
        vehicle = player.getVehicle();
        camera = player.getCamera();
        spectator = player.isSpectator();
        ignored = skip;
        current.getChunkSource().move(player);
        trackedSection = player.getLastSectionPos();
    }

    // A teleport may already have completed before physics starts this tick. Compare with
    // the last move, including sub-block movement that changes entity pairing distances.
    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.PROGRESS})
    boolean advance(@InfoParam(ParamTag.TIMESTAMP) int tick,
            @InfoParam(ParamTag.POSITION) Vec3 position, boolean changed) {
        if (!changed && position.equals(lastPosition) && tick - lastTick < IDLE_REFRESH_TICKS) return false;
        lastTick = tick;
        lastPosition = position;
        return true;
    }
}
