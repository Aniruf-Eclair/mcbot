package mcbot.forge.aniruf.activity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.ForgeAnirufBoundPlayers;
import mcbot.forge.aniruf.attack.ForgeAnirufAttackAccess;
import mcbot.forge.aniruf.interact.ForgeAnirufInteractAccess;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.activity.AnirufActivityReader;
import mcbot.platform.api.aniruf.activity.constant.AnirufActivityPhase;
import mcbot.platform.api.aniruf.activity.domain.AnirufActivityStateResult;
import mcbot.platform.api.aniruf.activity.domain.AnirufDigActivityParam;
import mcbot.platform.api.aniruf.activity.domain.AnirufMeleePressActivityParam;
import mcbot.platform.api.aniruf.activity.domain.AnirufUseActivityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Runs dig / melee / use activities across server ticks for the bound aniruf body. */
public final class ForgeAnirufActivityEngine implements AnirufActivityReader {

    private final Supplier<MinecraftServer> server;
    private final AnirufSession anirufSession;
    private final ForgeAnirufAttackAccess attackAccess;
    private final ForgeAnirufInteractAccess interactAccess;
    private final Map<Long, RuntimeActivity> activities = new HashMap<>();

    public ForgeAnirufActivityEngine(
            Supplier<MinecraftServer> server,
            AnirufSession anirufSession,
            ForgeAnirufAttackAccess attackAccess,
            ForgeAnirufInteractAccess interactAccess) {
        this.server = server;
        this.anirufSession = anirufSession;
        this.attackAccess = attackAccess;
        this.interactAccess = interactAccess;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
    public void ingest(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime, AnirufTickSinkCollector collector) {
        for (Long cancelId : collector.cancels()) {
            cancel(ref, cancelId);
        }
        for (Long releaseId : collector.releases()) {
            release(ref, releaseId);
        }
        for (AnirufDigActivityParam dig : collector.digs()) {
            startDig(ref, dig);
        }
        for (AnirufMeleePressActivityParam melee : collector.meleePresses()) {
            startMelee(ref, worldTime, melee);
        }
        for (AnirufUseActivityParam use : collector.uses()) {
            startUse(ref, use);
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
    public void tickActivities(@InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime) {
        ServerPlayer player;
        try {
            player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, ref);
        } catch (RuntimeException ex) {
            attackAccess.abortBlockDig(ref);
            activities.clear();
            return;
        }
        List<Long> ids = List.copyOf(activities.keySet());
        for (Long id : ids) {
            RuntimeActivity activity = activities.get(id);
            if (activity == null) {
                continue;
            }
            activity.advance(ref, worldTime, player);
            if (activity.terminal()) {
                activities.remove(id);
            }
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
    public void clear(@InfoParam(ParamTag.REFERENCE) AnirufRef ref) {
        attackAccess.abortBlockDig(ref);
        activities.clear();
    }

    /** Includes waiting activities that received no new input this tick. */
    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
    public boolean hasActivities() {
        return !activities.isEmpty();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
    @Override
    public Optional<AnirufActivityStateResult> state(@InfoParam(ParamTag.IDENTITY) long requestId) {
        RuntimeActivity activity = activities.get(requestId);
        if (activity == null) {
            return Optional.empty();
        }
        return Optional.of(activity.toView());
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.ASSESSMENT})
    private void cancel(@InfoParam(ParamTag.REFERENCE) AnirufRef ref, @InfoParam(ParamTag.IDENTITY) long requestId) {
        RuntimeActivity activity = activities.remove(requestId);
        if (activity == null) {
            return;
        }
        stopDigPresentationIfNeeded(ref, activity);
        activity.phase = AnirufActivityPhase.CANCELLED;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
    private void release(@InfoParam(ParamTag.REFERENCE) AnirufRef ref, @InfoParam(ParamTag.IDENTITY) long requestId) {
        RuntimeActivity activity = activities.remove(requestId);
        if (activity == null) {
            return;
        }
        stopDigPresentationIfNeeded(ref, activity);
        activity.phase = AnirufActivityPhase.SUCCEEDED;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
    private void stopDigPresentationIfNeeded(@InfoParam(ParamTag.REFERENCE) AnirufRef ref, RuntimeActivity activity) {
        if (activity instanceof DigActivity) {
            attackAccess.abortBlockDig(ref);
        }
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.DESTRUCTION, MethodTag.PROGRESS})
    private void startDig(@InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.GOAL) AnirufDigActivityParam param) {
        long id = param.getRequestId();
        RuntimeActivity existing = activities.get(id);
        if (existing instanceof DigActivity dig && dig.sameTarget(param)) {
            return;
        }
        if (existing instanceof DigActivity) {
            attackAccess.abortBlockDig(ref);
        }
        if (existing != null) {
            existing.phase = AnirufActivityPhase.CANCELLED;
        }
        activities.put(id, new DigActivity(id, param));
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.PROGRESS})
    private void startMelee(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime,
            @InfoParam(ParamTag.GOAL) AnirufMeleePressActivityParam param) {
        long id = param.getRequestId();
        activities.put(id, new MeleeActivity(id, param, worldTime));
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.PROGRESS})
    private void startUse(@InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.GOAL) AnirufUseActivityParam param) {
        long id = param.getRequestId();
        activities.put(id, new UseActivity(id, param));
    }

    private abstract static class RuntimeActivity {
        final long requestId;
        AnirufActivityPhase phase = AnirufActivityPhase.WAITING;

        RuntimeActivity(@InfoParam(ParamTag.IDENTITY) long requestId) {
            this.requestId = requestId;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
        boolean terminal() {
            return phase == AnirufActivityPhase.SUCCEEDED
                    || phase == AnirufActivityPhase.FAILED
                    || phase == AnirufActivityPhase.CANCELLED;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.PROGRESS})
        abstract void advance(@InfoParam(ParamTag.REFERENCE) AnirufRef ref,
                @InfoParam(ParamTag.TIMESTAMP) long worldTime, @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player);

        @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
        AnirufActivityStateResult toView() {
            AnirufActivityStateResult result = new AnirufActivityStateResult();
            result.setRequestId(requestId);
            result.setPhase(phase);
            return result;
        }
    }

    private final class DigActivity extends RuntimeActivity {
        private final AnirufDigActivityParam param;

        DigActivity(@InfoParam(ParamTag.IDENTITY) long requestId,
                @InfoParam(ParamTag.GOAL) AnirufDigActivityParam param) {
            super(requestId);
            this.param = param;
            phase = AnirufActivityPhase.ACTIVE;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
        boolean sameTarget(@InfoParam(ParamTag.GOAL) AnirufDigActivityParam other) {
            return param.getBlock() != null && param.getBlock().equals(other.getBlock());
        }

        @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.PROGRESS})
        @Override
        void advance(@InfoParam(ParamTag.REFERENCE) AnirufRef ref,
                @InfoParam(ParamTag.TIMESTAMP) long worldTime, @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
            AnirufBreakBlockParam breakParam = new AnirufBreakBlockParam(param.getBlock());
            breakParam.setFace(param.getFace());
            var breakResult = attackAccess.breakBlock(ref, breakParam);
            if (breakResult.isDestroyed()) {
                phase = AnirufActivityPhase.SUCCEEDED;
            } else if (!breakResult.isDigging()) {
                attackAccess.abortBlockDig(ref);
                phase = AnirufActivityPhase.FAILED;
            }
        }
    }

    private final class MeleeActivity extends RuntimeActivity {
        private final AnirufMeleePressActivityParam param;
        private final long startedAtWorldTime;
        private boolean swung;

        MeleeActivity(
                @InfoParam(ParamTag.IDENTITY) long requestId,
                @InfoParam(ParamTag.GOAL) AnirufMeleePressActivityParam param, long startedAtWorldTime) {
            super(requestId);
            this.param = param;
            this.startedAtWorldTime = startedAtWorldTime;
            phase = AnirufActivityPhase.WAITING;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.PROGRESS})
        @Override
        void advance(@InfoParam(ParamTag.REFERENCE) AnirufRef ref,
                @InfoParam(ParamTag.TIMESTAMP) long worldTime, @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
            Long timeout = param.getTimeoutAtWorldTime();
            if (timeout != null && worldTime > timeout) {
                phase = AnirufActivityPhase.FAILED;
                return;
            }
            Entity target = ForgeEntityRefs.resolve(server.get(), param.getTarget()).orElse(null);
            if (target == null || !target.isAlive()) {
                phase = AnirufActivityPhase.FAILED;
                return;
            }
            if (swung) {
                phase = AnirufActivityPhase.SUCCEEDED;
                return;
            }
            if (!param.isImmediateWeak()) {
                double min = param.getMinAttackStrength() != null ? param.getMinAttackStrength() : 0.9;
                if (player.getAttackStrengthScale(0f) < min) {
                    phase = AnirufActivityPhase.WAITING;
                    return;
                }
            }
            attackAccess.attackEntity(ref, new AnirufAttackEntityParam(param.getTarget()));
            swung = true;
            phase = AnirufActivityPhase.SUCCEEDED;
        }
    }

    private final class UseActivity extends RuntimeActivity {
        private final AnirufUseActivityParam param;

        UseActivity(@InfoParam(ParamTag.IDENTITY) long requestId,
                @InfoParam(ParamTag.GOAL) AnirufUseActivityParam param) {
            super(requestId);
            this.param = param;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.PROGRESS})
        @Override
        void advance(@InfoParam(ParamTag.REFERENCE) AnirufRef ref,
                @InfoParam(ParamTag.TIMESTAMP) long worldTime, @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
            if (param.getUse() == null) {
                phase = AnirufActivityPhase.FAILED;
                return;
            }
            var result = interactAccess.use(ref, param.getUse());
            phase = param.getUse().getPlacement() == null || result.isSuccess()
                    ? AnirufActivityPhase.SUCCEEDED : AnirufActivityPhase.FAILED;
        }
    }
}
