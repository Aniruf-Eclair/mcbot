package mcbot.forge.aniruf;

import java.util.ArrayList;
import java.util.function.Supplier;
import mcbot.aniruf.session.AnirufSessionPulseEnrichment;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.activity.ForgeAnirufActivityEngine;
import mcbot.forge.aniruf.embodiment.ForgeAnirufEmbodiment;
import mcbot.forge.aniruf.motion.ForgeAnirufMovementBridge;
import mcbot.forge.world.terrain.ForgeLoadedTerrain;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.control.AnirufControlResolver;
import mcbot.platform.api.aniruf.control.AnirufControlState;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.frame.AnirufAccessPortSource;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntityView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.HitResult;

/**
 * END-of-session-tick commit: control staging, pulse frame, then activity advancement.
 */
public final class ForgeAnirufSessionTickCommit {

    private final AnirufAccessPortSource portSource;
    private final EntityRead entityRead;
    private final ForgeAnirufMovementBridge movementBridge;
    private final ForgeAnirufActivityEngine activityEngine;
    private final ForgeIdleGazeAttention idleGaze;
    private final AnirufSessionPulseEnrichment pulseEnrichment = new AnirufSessionPulseEnrichment();

    public ForgeAnirufSessionTickCommit(
            AnirufAccessPortSource portSource,
            EntityRead entityRead,
            ForgeAnirufMovementBridge movementBridge,
            ForgeAnirufActivityEngine activityEngine,
            ForgeIdleGazeAttention idleGaze) {
        this.portSource = portSource;
        this.entityRead = entityRead;
        this.movementBridge = movementBridge;
        this.activityEngine = activityEngine;
        this.idleGaze = idleGaze;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void commit(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime,
            @InfoParam(ParamTag.SAMPLE_TICK) long serverTick,
            @InfoParam(ParamTag.GOAL) AnirufTickSinkCollector collector,
            @InfoParam(ParamTag.SUBJECT) ServerPlayer idleCandidate) {
        AnirufControlState control = AnirufControlResolver.resolve(worldTime, collector.controlOffers());
        movementBridge.stage(ref.uuid(), control);
        activityEngine.ingest(ref, worldTime, collector);
        EntityView view = entityRead.read(ref.entity()).view().orElse(null);
        boolean idle = !activityEngine.hasActivities() && collector.isEmpty() && canRest(idleCandidate);
        commitPulses(ref, worldTime, serverTick, collector, control, view,
                idle ? () -> sampleVisiblePlayer(idleCandidate) : null);
        activityEngine.tickActivities(ref, worldTime);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void commitPulses(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime,
            @InfoParam(ParamTag.SAMPLE_TICK) long serverTick,
            @InfoParam(ParamTag.GOAL) AnirufTickSinkCollector collector,
            @InfoParam(ParamTag.STATUS) AnirufControlState control,
            @InfoParam(ParamTag.EVIDENCE) EntityView view,
            @InfoParam(ParamTag.TARGET) Supplier<VecCoords> idlePlayerSample) {
        var idleTick = idleGaze.beginTick(ref, serverTick, view, idlePlayerSample != null && control.neutral());
        pulseEnrichment.enrich(ref, worldTime, collector, control, view, activityEngine,
                idleTick == null ? null : idlePlayerSample, idleTick);
        collector.pulses().commitPulses(portSource.ports(ref));
        idleGaze.feedback(pulseEnrichment.takeIdleGazeFeedback(collector));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.ASSESSMENT})
    private static boolean canRest(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        // Grounded players still carry a downward gravity velocity between physics ticks.
        if (!ForgeAnirufEmbodiment.isCompanion(player) || !player.isAlive() || player.isSpectator()
                || !player.onGround() || player.getDeltaMovement().y > 0
                || player.getDeltaMovement().horizontalDistanceSqr() > 1.0e-6
                || player.isPassenger() || player.isSleeping() || player.isSwimming()
                || player.isInWater() || player.isInLava() || player.isUsingItem() || player.swinging
                || player.containerMenu != player.inventoryMenu) return false;
        var pos = player.chunkPosition();
        var chunk = player.serverLevel().getChunkSource().getChunkNow(pos.x, pos.z);
        return chunk != null && chunk.getFluidState(player.blockPosition()).isEmpty();
    }

    /** One local candidate and at most one loaded-only sight ray, on occasional glance decisions. */
    @InfoMethod({MethodTag.SELF, MethodTag.OBSERVATION})
    private static VecCoords sampleVisiblePlayer(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        int range = 8;
        var level = player.serverLevel();
        var nearby = new ArrayList<ServerPlayer>(1);
        level.getEntities(EntityTypeTest.forClass(ServerPlayer.class), player.getBoundingBox().inflate(range),
                other -> other != player && other.isAlive() && !other.isSpectator()
                        && !other.isInvisible() && !other.isInvisibleTo(player)
                        && player.distanceToSqr(other) <= range * range, nearby, 1);
        if (nearby.isEmpty()) return null;
        var point = nearby.get(0).getEyePosition();
        var terrain = ForgeLoadedTerrain.of(level);
        var ray = new ClipContext(player.getEyePosition(), point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player);
        return clearSight(terrain, ray) ? VecCoords.of(point.x, point.y, point.z) : null;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    static boolean clearSight(ForgeLoadedTerrain terrain, ClipContext ray) {
        return terrain.clip(ray).getType() == HitResult.Type.MISS && !terrain.incomplete();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void clearPulseEnrichment() {
        pulseEnrichment.reset();
        clearIdleBinding();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void clearIdleBinding() {
        idleGaze.clearBinding();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public void stopIdleGaze() {
        idleGaze.close();
        pulseEnrichment.reset();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    ForgeAnirufActivityEngine activityEngine() {
        return activityEngine;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    ForgeAnirufMovementBridge movementBridge() {
        return movementBridge;
    }
}
