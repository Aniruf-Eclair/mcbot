package mcbot.forge.aniruf.attack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.ForgeAnirufBoundPlayers;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityResult;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockResult;
import mcbot.platform.api.block.BlockRef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;

public final class ForgeAnirufAttackAccess implements AnirufAttackAccess {
    private final Supplier<MinecraftServer> server;
    private final AnirufSession anirufSession;
    /** In-progress survival dig per aniruf UUID (pos + face for abort). */
    @InfoParam(ParamTag.IDENTITY)
    private final Map<UUID, DigSession> digSessions = new ConcurrentHashMap<>();

    public ForgeAnirufAttackAccess(Supplier<MinecraftServer> server, AnirufSession anirufSession) {
        this.server = server;
        this.anirufSession = anirufSession;
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public AnirufAttackEntityResult attackEntity(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufAttackEntityParam param) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        AnirufAttackEntityResult result = new AnirufAttackEntityResult();
        if (player.isSpectator()) {
            result.setCancelled(true);
            result.setHit(false);
            return result;
        }
        Entity target = ForgeEntityRefs.resolve(server.get(), param.getTarget())
                .orElseThrow(() -> ForgeException.invalidState("Attack target not found: " + param.getTarget().uuid()));
        if (!ForgeEntityRefs.dimensionKey(target.level()).equals(ForgeEntityRefs.dimensionKey(player.level()))) {
            throw ForgeException.invalidState("Attack target wrong dimension");
        }
        if (!param.isMainHand()) {
            // R0: melee attack path mirrors main-hand left click only
            result.setCancelled(true);
            result.setHit(false);
            return result;
        }
        player.attack(target);
        result.setHit(true);
        result.setCancelled(false);
        return result;
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.DESTRUCTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public AnirufBreakBlockResult breakBlock(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufBreakBlockParam param) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        BlockRef blockRef = param.getBlock();
        if (!blockRef.dimensionKey().equals(self.dimensionKey())) {
            throw ForgeException.invalidState("Block dimension does not match aniruf body");
        }
        ServerLevel level = ForgeEntityRefs.level(server.get(), blockRef.dimensionKey());
        if (level == null) {
            throw ForgeException.invalidState("Unknown dimension: " + blockRef.dimensionKey());
        }
        if (!level.dimension().equals(player.level().dimension())) {
            throw ForgeException.invalidState("Block not in aniruf player's dimension");
        }
        AnirufBreakBlockResult result = new AnirufBreakBlockResult();
        if (player.isSpectator()) {
            abortBlockDig(self);
            result.setDigging(false);
            result.setDestroyed(false);
            return result;
        }
        BlockPos pos = toBlockPos(blockRef);
        Direction face = resolveFace(param.getFace());
        BlockState stateBefore = level.getBlockState(pos);
        if (stateBefore.isAir()) {
            abortBlockDig(self);
            result.setDigging(false);
            result.setDestroyed(false);
            return result;
        }
        if (player.gameMode.isCreative()) {
            boolean destroyed = player.gameMode.destroyBlock(pos);
            if (destroyed) {
                digSessions.remove(self.uuid());
            }
            result.setDigging(false);
            result.setDestroyed(destroyed);
            result.setDestroyProgress(destroyed ? 1.0f : null);
            return result;
        }
        ServerPlayerGameMode gameMode = player.gameMode;
        int seq = (int) level.getGameTime();
        int maxBuild = level.getMaxBuildHeight();
        DigSession session = digSessions.get(self.uuid());
        if (session != null && !session.pos.equals(pos)) {
            abortDig(player, level, session, seq, maxBuild);
            digSessions.remove(self.uuid());
            session = null;
        }
        if (session == null) {
            gameMode.handleBlockBreakAction(
                    pos, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, face, maxBuild, seq);
            digSessions.put(self.uuid(), new DigSession(pos.immutable(), face));
        }
        gameMode.tick();
        player.swing(InteractionHand.MAIN_HAND);
        boolean destroyed = level.getBlockState(pos).isAir();
        if (destroyed) {
            digSessions.remove(self.uuid());
        }
        result.setDigging(!destroyed);
        result.setDestroyed(destroyed);
        result.setDestroyProgress(destroyed ? 1.0f : null);
        return result;
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.DESTRUCTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public void abortBlockDig(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        DigSession session = digSessions.remove(self.uuid());
        if (session == null) {
            return;
        }
        ServerPlayer player = resolveBoundPlayer(self);
        if (player == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        int seq = (int) level.getGameTime();
        abortDig(player, level, session, seq, level.getMaxBuildHeight());
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.OBSERVATION})
    private ServerPlayer resolveBoundPlayer(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        AnirufRef bound = anirufSession.bound().orElse(null);
        if (bound == null
                || !bound.uuid().equals(self.uuid())
                || !bound.dimensionKey().equals(self.dimensionKey())) {
            return null;
        }
        return ForgeEntityRefs.resolvePlayer(server.get(), self.entity()).orElse(null);
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.STATE})
    private static void abortDig(
            @InfoParam(ParamTag.PARTICIPANT)
            ServerPlayer player, ServerLevel level, DigSession session, int seq,
                    @InfoParam(ParamTag.CONSTRAINT) int maxBuild) {
        player.gameMode.handleBlockBreakAction(
                session.pos,
                ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
                session.face,
                maxBuild,
                seq);
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.OBSERVATION})
    private static Direction resolveFace(@InfoParam(ParamTag.NAME) String faceName) {
        if (faceName == null || faceName.isBlank()) {
            return Direction.UP;
        }
        Direction resolved = Direction.byName(faceName.toLowerCase());
        return resolved != null ? resolved : Direction.UP;
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.STATE})
    private static BlockPos toBlockPos(@InfoParam(ParamTag.REFERENCE) BlockRef ref) {
        var c = ref.block();
        return new BlockPos(c.x(), c.y(), c.z());
    }

    private static final class DigSession {
        @InfoParam(ParamTag.POSITION)
        final BlockPos pos;
        @InfoParam(ParamTag.DIRECTION)
        final Direction face;

        DigSession(@InfoParam(ParamTag.POSITION) BlockPos pos, @InfoParam(ParamTag.DIRECTION) Direction face) {
            this.pos = pos;
            this.face = face;
        }
    }
}