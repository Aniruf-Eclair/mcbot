package mcbot.aniruf.motion.session;

import static mcbot.aniruf.motion.session.constant.IdleGazeLimits.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.look.GazeProfile;
import mcbot.aniruf.motion.look.LookTurn;
import mcbot.aniruf.motion.look.MotionMovementBearings;
import mcbot.aniruf.motion.session.domain.IdleGazeFeedbackResult;
import mcbot.aniruf.motion.session.domain.IdleGazeSuggestionParam;
import mcbot.aniruf.motion.session.enums.IdleGazeFeedbackStage;
import mcbot.aniruf.motion.session.enums.IdleGazeReturnStyle;
import mcbot.aniruf.motion.session.enums.IdleGazeSector;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityView;

/** One quiet stretch of a binding. Only turns emit pulses, never pauses or dwells. */
@Slf4j
@RequiredArgsConstructor
final class IdleGaze {
    private enum Phase { LEVELING, PAUSE, TURNING, DWELL, RETURNING }

    private final RandomGenerator random;
    private final LookTurn turn = GazeProfile.SOFT.lookTurn();
    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef binding;
    @InfoParam(ParamTag.IDENTITY)
    private Long generation, lastAcceptedSuggestionId;
    @InfoParam(ParamTag.IDENTITY)
    private long fallbackGazeId, gazeId;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private long frameTick, lastQuietTick;
    @InfoParam(ParamTag.DEADLINE)
    private long readyTick, holdUntil;
    @InfoParam({ParamTag.POSITION, ParamTag.EYE})
    private VecCoords eyes;
    @InfoParam(ParamTag.ORIENTATION)
    private float restYaw, restPitch, expectedYaw, expectedPitch, targetYaw, targetPitch;
    @InfoParam(ParamTag.DURATION)
    private int dwellTicks;
    @InfoParam(ParamTag.PREFERENCE)
    private IdleGazeReturnStyle returnStyle;
    @InfoParam(ParamTag.PROGRESS)
    private Phase phase;
    @InfoParam(ParamTag.PROGRESS)
    private IdleGazeFeedbackStage settling;
    @InfoParam(ParamTag.STATUS)
    private boolean activeGaze, suggested;
    @InfoParam(ParamTag.RESULT)
    private List<IdleGazeFeedbackResult> feedback;

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void clear() {
        discardQuietStretch();
        binding = null;
        generation = null;
        lastAcceptedSuggestionId = null;
        fallbackGazeId = 0;
        feedback = null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void beginFrame(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.SAMPLE_TICK) long tick,
            @InfoParam(ParamTag.IDENTITY) Long bindingGeneration) {
        feedback = null;
        if (binding != ref || !Objects.equals(generation, bindingGeneration) || tick < frameTick) {
            clear();
            binding = ref;
            generation = bindingGeneration;
        }
        frameTick = tick;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void giveWay() {
        if (activeGaze) {
            report(IdleGazeFeedbackStage.YIELDED);
        }
        discardQuietStretch();
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private void discardQuietStretch() {
        if (eyes != null && lastQuietTick >= readyTick) {
            log.debug("idle_gaze event=yield last_tick={}", lastQuietTick);
        }
        eyes = null;
        turn.reset();
        settling = null;
        activeGaze = false;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    MotionLookIntent tick(
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView view,
            @InfoParam(ParamTag.TARGET) Supplier<VecCoords> nearbyPlayer,
            @InfoParam(ParamTag.GOAL) IdleGazeSuggestionParam suggestion) {
        // A direct look or teleport can bypass the collector. Start over at the new pose.
        if (frameTick != lastQuietTick + 1 || !view.eyePosition().equals(eyes)
                || Math.abs(yawDelta(expectedYaw, view.yaw())) > TURN_TOLERANCE
                || Math.abs(expectedPitch - view.pitch()) > TURN_TOLERANCE) {
            giveWay();
            eyes = view.eyePosition();
            readyTick = frameTick + QUIET_TICKS;
            restYaw = expectedYaw = targetYaw = view.yaw();
            expectedPitch = view.pitch();
            restPitch = targetPitch = Math.abs(expectedPitch) <= REST_SPAN ? expectedPitch : 0f;
            phase = Phase.LEVELING;
        }
        lastQuietTick = frameTick;
        if (frameTick < readyTick) return null;
        if (settling != null) reportSettled(settling, view);

        if (phase == Phase.LEVELING) {
            if (targetPitch == view.pitch() && yawDelta(targetYaw, view.yaw()) == 0f) {
                beginPause();
            } else if (!activeGaze) {
                startGaze(++fallbackGazeId, false);
                report(IdleGazeFeedbackStage.RETURNING);
                log.debug("idle_gaze event=level tick={} from_pitch={} pitch={}", frameTick, view.pitch(), targetPitch);
            }
        }

        if (phase == Phase.PAUSE) {
            boolean pauseEnded = frameTick >= holdUntil;
            if (suggestion == null || !(pauseEnded || suggestion.isInterruptPause()) || !accept(suggestion)) {
                if (!pauseEnded) return null;
                chooseFallbackGlance(nearbyPlayer);
            }
        } else if (phase == Phase.DWELL) {
            if (frameTick < holdUntil) return null;
            finishDwellKeepingHeading(view);
            return null;
        }

        var step = turn.advance(view.yaw(), view.pitch(), targetYaw, targetPitch);
        expectedYaw = step.yaw();
        expectedPitch = step.pitch();
        boolean turnNeeded = expectedYaw != view.yaw() || expectedPitch != view.pitch();
        if (step.settled()) settle(view, turnNeeded);
        if (!turnNeeded) return null;

        var submitted = report(IdleGazeFeedbackStage.TURN_COMMITTED);
        if (submitted != null) {
            submitted.setFromYaw(view.yaw());
            submitted.setFromPitch(view.pitch());
            submitted.setExpectedYaw(expectedYaw);
            submitted.setExpectedPitch(expectedPitch);
        }
        var intent = new MotionLookIntent();
        intent.setYaw(expectedYaw);
        intent.setPitch(expectedPitch);
        return intent;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    private boolean accept(@InfoParam(ParamTag.GOAL) IdleGazeSuggestionParam suggestion) {
        if (generation == null || !generation.equals(suggestion.getGeneration())
                || suggestion.getSuggestionId() == null || suggestion.getSuggestionId().equals(lastAcceptedSuggestionId)
                || suggestion.getAvailableTick() == null || suggestion.getAvailableTick() > frameTick
                || suggestion.getExpiresTick() == null || suggestion.getExpiresTick() <= frameTick
                || suggestion.getTarget() == null || suggestion.getDwellTicks() == null
                || suggestion.getReturnStyle() == null) {
            return false;
        }
        switch (suggestion.getTarget()) {
            case POINT -> {
                var point = suggestion.getHitPos();
                if (point == null || !Double.isFinite(point.x()) || !Double.isFinite(point.y())
                        || !Double.isFinite(point.z())) return false;
                boolean vertical = point.x() == eyes.x() && point.z() == eyes.z();
                if (vertical && point.y() == eyes.y()) return false;
                var angles = MotionMovementBearings.yawPitchToward(
                        eyes.x(), eyes.y(), eyes.z(), point.x(), point.y(), point.z());
                targetYaw = vertical ? expectedYaw : angles[0];
                targetPitch = angles[1];
            }
            case WORLD_SECTOR -> {
                var sector = suggestion.getSector();
                if (sector == null || sector == IdleGazeSector.HERE) return false;
                targetYaw = sector.getYaw() == null ? expectedYaw : sector.getYaw();
                targetPitch = sector.getPitch();
            }
        }
        lastAcceptedSuggestionId = suggestion.getSuggestionId();
        dwellTicks = Math.min(MAX_SUGGESTED_DWELL, Math.max(MIN_SUGGESTED_DWELL, suggestion.getDwellTicks()));
        returnStyle = suggestion.getReturnStyle();
        phase = Phase.TURNING;
        startGaze(lastAcceptedSuggestionId, true);
        report(IdleGazeFeedbackStage.ACCEPTED);
        log.debug("idle_gaze event=suggestion tick={} generation={} gaze={} target={} sector={} yaw={} pitch={} dwell={}",
                frameTick, generation, gazeId, suggestion.getTarget(), suggestion.getSector(),
                targetYaw, targetPitch, dwellTicks);
        return true;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    private void chooseFallbackGlance(@InfoParam(ParamTag.TARGET) Supplier<VecCoords> nearbyPlayer) {
        boolean towardPlayer = choosePlayerGlance(nearbyPlayer);
        if (!towardPlayer) {
            float offset = random.nextFloat(MIN_GLANCE_YAW, MAX_GLANCE_YAW);
            targetYaw = restYaw + (random.nextBoolean() ? offset : -offset);
            targetPitch = random.nextFloat(-MAX_GLANCE_PITCH, MAX_GLANCE_PITCH);
        }
        returnStyle = IdleGazeReturnStyle.NEAR_REST_HEADING;
        phase = Phase.TURNING;
        startGaze(++fallbackGazeId, false);
        report(IdleGazeFeedbackStage.ACCEPTED);
        log.debug("idle_gaze event=glance tick={} yaw={} pitch={} toward_player={}",
                frameTick, targetYaw, targetPitch, towardPlayer);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private boolean choosePlayerGlance(@InfoParam(ParamTag.TARGET) Supplier<VecCoords> nearbyPlayer) {
        // Sample once, never keep an entity or follow it while turning.
        if (random.nextInt(PLAYER_CHANCE_DENOMINATOR) != 0) return false;
        VecCoords point = nearbyPlayer.get();
        if (point == null) return false;
        var angles = MotionMovementBearings.yawPitchToward(
                eyes.x(), eyes.y(), eyes.z(), point.x(), point.y(), point.z());
        float offset = yawDelta(restYaw, angles[0]);
        if (Math.abs(offset) <= MAX_GLANCE_YAW && Math.abs(angles[1]) <= MAX_GLANCE_PITCH) {
            targetYaw = restYaw + offset;
            targetPitch = angles[1];
            return true;
        }
        return false;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private void startGaze(@InfoParam(ParamTag.IDENTITY) long id, @InfoParam(ParamTag.SOURCE) boolean advised) {
        activeGaze = true;
        gazeId = id;
        suggested = advised;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private void finishDwellKeepingHeading(
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView view) {
        restYaw = expectedYaw;
        restPitch = expectedPitch;
        beginPause();
        reportSettled(IdleGazeFeedbackStage.COMPLETED, view);
        log.debug("idle_gaze event=dwell_rest tick={} yaw={} pitch={}", frameTick, restYaw, restPitch);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    private void beginReturn() {
        targetYaw = restYaw;
        targetPitch = restPitch;
        if (returnStyle == IdleGazeReturnStyle.NEAR_REST_HEADING) {
            targetYaw += random.nextFloat(-REST_SPAN, REST_SPAN);
            targetPitch = random.nextFloat(-REST_SPAN, REST_SPAN);
        }
        phase = Phase.RETURNING;
        report(IdleGazeFeedbackStage.RETURNING);
        log.debug("idle_gaze event=return tick={} yaw={} pitch={}", frameTick, targetYaw, targetPitch);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private void beginPause() {
        phase = Phase.PAUSE;
        holdUntil = frameTick + random.nextInt(MIN_PAUSE, MAX_PAUSE + 1);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private void settle(@InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView view,
            @InfoParam(ParamTag.EXPECTED) boolean turnNeeded) {
        IdleGazeFeedbackStage next;
        if (phase == Phase.TURNING) {
            phase = Phase.DWELL;
            holdUntil = frameTick + (suggested ? dwellTicks : random.nextInt(MIN_DWELL, MAX_DWELL + 1));
            next = IdleGazeFeedbackStage.ARRIVED;
        } else {
            beginPause();
            next = IdleGazeFeedbackStage.COMPLETED;
        }
        if (turnNeeded) {
            // The next sampled pose confirms the final pulse, or causes giveWay if it disagrees.
            settling = next;
        } else {
            reportSettled(next, view);
        }
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    private void reportSettled(@InfoParam(ParamTag.PROGRESS) IdleGazeFeedbackStage stage,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView view) {
        var result = report(stage);
        if (result != null) {
            result.setObservedYaw(view.yaw());
            result.setObservedPitch(view.pitch());
        }
        settling = null;
        if (stage == IdleGazeFeedbackStage.COMPLETED) activeGaze = false;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    private IdleGazeFeedbackResult report(@InfoParam(ParamTag.PROGRESS) IdleGazeFeedbackStage stage) {
        if (generation == null || !activeGaze) return null;
        var result = new IdleGazeFeedbackResult();
        result.setGeneration(generation);
        result.setDimension(binding.dimensionKey());
        result.setServerTick(frameTick);
        result.setGazeId(gazeId);
        result.setSuggested(suggested);
        result.setStage(stage);
        if (feedback == null) feedback = new ArrayList<>(3);
        feedback.add(result);
        return result;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    List<IdleGazeFeedbackResult> takeFeedback() {
        if (feedback == null) return List.of();
        List<IdleGazeFeedbackResult> committed = List.copyOf(feedback);
        feedback = null;
        if (log.isDebugEnabled()) {
            for (var step : committed) {
                log.debug("idle_gaze stage={} generation={} gaze={} suggested={} tick={} from=({}, {}) expected=({}, {}) observed=({}, {})",
                        step.getStage(), step.getGeneration(), step.getGazeId(), step.isSuggested(),
                        step.getServerTick(), step.getFromYaw(), step.getFromPitch(),
                        step.getExpectedYaw(), step.getExpectedPitch(), step.getObservedYaw(), step.getObservedPitch());
            }
        }
        return committed;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static float yawDelta(@InfoParam({ParamTag.ORIGIN, ParamTag.ORIENTATION}) float from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.ORIENTATION}) float to) {
        return (float) Math.IEEEremainder(to - from, 360);
    }
}
