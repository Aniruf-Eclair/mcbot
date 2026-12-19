package mcbot.aniruf.motion.session;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.motion.actuate.MotionActuation;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.look.GazeProfile;
import mcbot.aniruf.motion.look.LookTurnMotionShaper;
import mcbot.aniruf.motion.look.MotionLookStepState;
import mcbot.aniruf.motion.look.MotionMovementBearings;
import mcbot.aniruf.motion.look.MotionStepFrame;
import mcbot.aniruf.motion.session.domain.IdleGazeFeedbackResult;
import mcbot.aniruf.motion.session.domain.IdleGazeTickParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.activity.AnirufActivityReader;
import mcbot.platform.api.aniruf.activity.constant.AnirufActivityPhase;
import mcbot.platform.api.aniruf.activity.domain.AnirufActivityStateResult;
import mcbot.platform.api.aniruf.activity.domain.AnirufDigActivityParam;
import mcbot.platform.api.aniruf.control.AnirufControlState;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.frame.AnirufActionKeys;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityView;

/**
 * Per-session enrichment before platform commit: dig gaze, locomotion posture and optional idle gaze.
 *
 * <p>Look easing uses {@link LookTurnMotionShaper}: {@link GazeProfile#SOCIAL} for dig gaze (slower than
 * combat tracking), {@link GazeProfile#SOFT} for locomotion head/body yaw toward travel heading,
 * pitch toward horizontal while running, and torso easing from {@link EntityView#bodyYaw()} when present.
 * {@link #beginLookSteps} each tick with {@link AnirufRef} and {@code worldTime} as entity key/age per
 * {@code mod/an-motion} README.
 */
public final class MotionSessionPulseEnrichment {

    /** Deliberate block gaze — slower than {@link GazeProfile#COMBAT}, faster than idle {@link GazeProfile#SOFT}. */
    private static final GazeProfile DIG_GAZE = GazeProfile.SOCIAL;

    /** Run/posture torso alignment — capped yaw per tick so head and body ease with travel heading. */
    private static final GazeProfile LOCOMOTION_GAZE = GazeProfile.SOFT;

    /** Horizontal look target while running (after dig or other downward gaze). */
    private static final float LOCOMOTION_RUN_PITCH_DEG = 0f;

    /**
     * When torso yaw lags travel heading by more than this, snap {@link AnirufBodyTurnParam} once so
     * run animation does not stay sideways behind the player.
     */
    private static final float LOCOMOTION_BODY_SNAP_DEG = 30f;

    private final LookTurnMotionShaper digLookShaper = new LookTurnMotionShaper(DIG_GAZE);
    private final LookTurnMotionShaper locomotionHeadShaper = new LookTurnMotionShaper(LOCOMOTION_GAZE);
    private final LookTurnMotionShaper locomotionBodyShaper = new LookTurnMotionShaper(LOCOMOTION_GAZE);

    @InfoParam(ParamTag.REFERENCE)
    private final Map<Long, BlockRef> digTargetsByRequestId = new HashMap<>();
    private final IdleGaze idleGaze;
    @InfoParam(ParamTag.REFERENCE)
    private AnirufTickSinkCollector pendingIdleFeedback;

    public MotionSessionPulseEnrichment() {
        this(new Random());
    }

    MotionSessionPulseEnrichment(RandomGenerator random) {
        idleGaze = new IdleGaze(random);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public void reset() {
        pendingIdleFeedback = null;
        idleGaze.clear();
        digTargetsByRequestId.clear();
        digLookShaper.clearIncrementalHistory();
        locomotionHeadShaper.clearIncrementalHistory();
        locomotionBodyShaper.clearIncrementalHistory();
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public void enrich(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime,
            AnirufTickSinkCollector collector,
            @InfoParam(ParamTag.STATUS) AnirufControlState control,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView entityView,
            AnirufActivityReader activityReader) {
        enrich(ref, worldTime, collector, control, entityView, activityReader, null);
    }

    /** Only a qualified idle companion supplies a player sampler. A sample may yield no visible point. */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public void enrich(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime,
            AnirufTickSinkCollector collector,
            @InfoParam(ParamTag.STATUS) AnirufControlState control,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView entityView,
            AnirufActivityReader activityReader,
            @InfoParam(ParamTag.TARGET) Supplier<VecCoords> idlePlayerSample) {
        enrich(ref, worldTime, collector, control, entityView, activityReader, idlePlayerSample, null);
    }

    /**
     * Adds idle gaze using the server tick for quiet time and suggestion validity.
     * A null player sampler means the body cannot rest or the driver is busy.
     */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public void enrich(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime,
            @InfoParam(ParamTag.GOAL) AnirufTickSinkCollector collector,
            @InfoParam(ParamTag.STATUS) AnirufControlState control,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView entityView,
            @InfoParam(ParamTag.STATUS) AnirufActivityReader activityReader,
            @InfoParam(ParamTag.TARGET) Supplier<VecCoords> idlePlayerSample,
            @InfoParam(ParamTag.GOAL) IdleGazeTickParam idleTick) {
        boolean hasServerClock = idleTick != null && idleTick.getServerTick() != null && idleTick.getGeneration() != null;
        pendingIdleFeedback = hasServerClock ? collector : null;
        idleGaze.beginFrame(ref, hasServerClock ? idleTick.getServerTick() : worldTime,
                hasServerClock ? idleTick.getGeneration() : null);
        registerDigTargets(collector);
        pruneDigTargets(activityReader);
        if (entityView != null) {
            beginLookSteps(ref, worldTime);
            if (!collector.pulses().contains(AnirufActionKeys.LOOK)) {
                applyDigGaze(ref, collector, entityView, activityReader);
            }
            applyLocomotionPosture(collector, control, entityView);
        }
        if (idlePlayerSample == null || entityView == null || !control.neutral() || !collector.isEmpty()) {
            idleGaze.giveWay();
            return;
        }
        var look = idleGaze.tick(entityView, idlePlayerSample, hasServerClock ? idleTick.getSuggestion() : null);
        if (look != null) MotionActuation.applyLook(collector, look);
    }

    /**
     * Call once after the matching collector's pulse commit returns. A committed turn describes the
     * submitted pose. Verify it against a subsequent pose sample before treating it as observed.
     */
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    public List<IdleGazeFeedbackResult> takeIdleGazeFeedback(
            @InfoParam(ParamTag.REFERENCE) AnirufTickSinkCollector committedCollector) {
        if (committedCollector == null || committedCollector != pendingIdleFeedback) return List.of();
        pendingIdleFeedback = null;
        return idleGaze.takeFeedback();
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private void beginLookSteps(@InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime) {
        int entityAge = saturatedWorldTime(worldTime);
        MotionStepFrame frame = new MotionStepFrame(worldTime);
        digLookShaper.beginIncrementalStep(ref, entityAge, frame);
        locomotionHeadShaper.beginIncrementalStep(ref, entityAge, frame);
        locomotionBodyShaper.beginIncrementalStep(ref, entityAge, frame);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static int saturatedWorldTime(@InfoParam(ParamTag.TIMESTAMP) long worldTime) {
        if (worldTime > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        if (worldTime < Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        return (int) worldTime;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private void registerDigTargets(AnirufTickSinkCollector collector) {
        for (AnirufDigActivityParam dig : collector.digs()) {
            if (dig.getBlock() != null) {
                digTargetsByRequestId.put(dig.getRequestId(), dig.getBlock());
            }
        }
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private void pruneDigTargets(AnirufActivityReader activityReader) {
        Iterator<Map.Entry<Long, BlockRef>> it = digTargetsByRequestId.entrySet().iterator();
        while (it.hasNext()) {
            long requestId = it.next().getKey();
            Optional<AnirufActivityStateResult> state = activityReader.state(requestId);
            if (state.isEmpty()) {
                it.remove();
                continue;
            }
            AnirufActivityPhase phase = state.get().getPhase();
            if (phase != AnirufActivityPhase.ACTIVE && phase != AnirufActivityPhase.WAITING) {
                it.remove();
            }
        }
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    private void applyDigGaze(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            AnirufTickSinkCollector collector,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView entityView,
            AnirufActivityReader activityReader) {
        double eyeX = entityView.eyePosition().x();
        double eyeY = entityView.eyePosition().y();
        double eyeZ = entityView.eyePosition().z();
        String dimension = ref.dimensionKey();
        float currentYaw = entityView.yaw();
        float currentPitch = entityView.pitch();
        MotionLookStepState step = new MotionLookStepState(currentYaw, currentPitch);

        for (Map.Entry<Long, BlockRef> entry : digTargetsByRequestId.entrySet()) {
            long requestId = entry.getKey();
            BlockRef block = entry.getValue();
            if (!dimension.equals(block.dimensionKey())) {
                continue;
            }
            Optional<AnirufActivityStateResult> state = activityReader.state(requestId);
            if (state.isEmpty()) {
                continue;
            }
            AnirufActivityPhase phase = state.get().getPhase();
            if (phase != AnirufActivityPhase.ACTIVE && phase != AnirufActivityPhase.WAITING) {
                continue;
            }
            float[] angles = MotionMovementBearings.yawPitchTowardBlockCenter(eyeX, eyeY, eyeZ, block);
            MotionLookIntent intent = new MotionLookIntent();
            intent.setYaw(angles[0]);
            intent.setPitch(angles[1]);
            MotionActuation.applyLook(collector, intent, digLookShaper, step);
        }
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    private void applyLocomotionPosture(
            AnirufTickSinkCollector collector,
            @InfoParam(ParamTag.STATUS) AnirufControlState control,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView entityView) {
        if (control.neutral() || control.keepsView()
                || !MotionMovementBearings.hasMovementIntent(control.forward(), control.strafe())) {
            return;
        }
        float currentYaw = entityView.yaw();
        float currentPitch = entityView.pitch();
        double forward = control.forward();
        double strafe = control.strafe();
        // Pure backward: keep head/body yaw like vanilla (face stays, bridge moves relative to head).
        float targetYaw = isPureBackward(forward, strafe)
                ? currentYaw
                : MotionMovementBearings.movementHeadingDeg(currentYaw, forward, strafe);
        float bodyCurrentYaw = entityView.bodyYaw().orElse(currentYaw);

        AnirufBodyTurnParam body = new AnirufBodyTurnParam();
        body.setBodyYaw(resolveLocomotionBodyYaw(targetYaw, bodyCurrentYaw));
        MotionActuation.applyBodyTurn(collector, body);

        if (!collector.pulses().contains(AnirufActionKeys.LOOK)) {
            MotionLookIntent intent = new MotionLookIntent();
            intent.setYaw(targetYaw);
            intent.setPitch(LOCOMOTION_RUN_PITCH_DEG);
            MotionLookStepState headStep = new MotionLookStepState(currentYaw, currentPitch);
            MotionActuation.applyLook(collector, intent, locomotionHeadShaper, headStep);
        }
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OBSERVATION})
    private float resolveLocomotionBodyYaw(@InfoParam(ParamTag.ORIENTATION) float targetYaw, float bodyCurrentYaw) {
        if (Math.abs(shortestYawDeltaDeg(bodyCurrentYaw, targetYaw)) > LOCOMOTION_BODY_SNAP_DEG) {
            return targetYaw;
        }
        MotionLookIntent bodyIntent = new MotionLookIntent();
        bodyIntent.setYaw(targetYaw);
        bodyIntent.setPitch(LOCOMOTION_RUN_PITCH_DEG);
        MotionLookStepState bodyStep = new MotionLookStepState(bodyCurrentYaw, LOCOMOTION_RUN_PITCH_DEG);
        return locomotionBodyShaper.shape(bodyIntent, bodyStep).getYaw();
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static boolean isPureBackward(@InfoParam(ParamTag.DIRECTION) double forward,
            @InfoParam(ParamTag.DIRECTION) double strafe) {
        return forward < -1.0e-6 && Math.abs(strafe) <= 1.0e-6;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static float shortestYawDeltaDeg(float fromDeg, float toDeg) {
        float delta = toDeg - fromDeg;
        while (delta > 180f) {
            delta -= 360f;
        }
        while (delta < -180f) {
            delta += 360f;
        }
        return delta;
    }
}
