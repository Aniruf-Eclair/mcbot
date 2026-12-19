package mcbot.forge.aniruf;

import static mcbot.aniruf.motion.session.constant.IdleGazeLimits.TURN_TOLERANCE;
import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.util.List;
import java.util.function.Supplier;
import mcbot.aniruf.motion.session.domain.IdleGazeFeedbackResult;
import mcbot.aniruf.motion.session.domain.IdleGazeSuggestionParam;
import mcbot.aniruf.motion.session.domain.IdleGazeTickParam;
import mcbot.aniruf.motion.session.enums.IdleGazeReturnStyle;
import mcbot.aniruf.motion.session.enums.IdleGazeSector;
import mcbot.aniruf.motion.session.enums.IdleGazeTarget;
import mcbot.aniruf.perception.events.PerceptionMemory;
import mcbot.aniruf.perception.events.enums.EvidenceCoverage;
import mcbot.aniruf.perception.events.enums.EvidenceRange;
import mcbot.aniruf.perception.events.enums.WorldSector;
import mcbot.aniruf.perception.survey.domain.PassiveVisionResult;
import mcbot.aniruf.perception.survey.enums.EvidenceStrength;
import mcbot.attention.gaze.IdleGazeAttention;
import mcbot.attention.gaze.domain.IdleGazeEvidenceView;
import mcbot.attention.gaze.domain.IdleGazeFeedbackParam;
import mcbot.attention.gaze.domain.IdleGazeQueryParam;
import mcbot.attention.gaze.domain.IdleGazeSnapshotParam;
import mcbot.attention.gaze.domain.IdleGazeSourceView;
import mcbot.attention.gaze.domain.IdleGazeSuggestionResult;
import mcbot.attention.gaze.enums.IdleGazeCoverage;
import mcbot.attention.gaze.enums.IdleGazeRange;
import mcbot.attention.gaze.enums.IdleGazeSource;
import mcbot.attention.gaze.enums.IdleGazeStage;
import mcbot.attention.gaze.enums.IdleGazeStrength;
import mcbot.attention.wake.WakeSink;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityView;
import net.minecraft.util.Mth;

/** Server-thread adapter between passive publications, Attention and the existing session pulse path. */
public final class ForgeIdleGazeAttention implements AutoCloseable {
    @InfoParam(SUBJECT) private final Supplier<AnirufRef> currentBinding;
    private final PerceptionMemory sounds;
    private final IdleGazeAttention attention;
    @InfoParam(SUBJECT) private AnirufRef binding;
    @InfoParam(IDENTITY) private long generation;
    @InfoParam(SAMPLE_TICK) private long lastTick = -1;
    @InfoParam(IDENTITY) private Long soundVersion;
    @InfoParam(RESULT) private IdleGazeFeedbackParam pendingTurn;
    private boolean closed;

    public ForgeIdleGazeAttention(@InfoParam(SUBJECT) Supplier<AnirufRef> currentBinding, PerceptionMemory sounds) {
        this(currentBinding, sounds, null);
    }

    public ForgeIdleGazeAttention(@InfoParam(SUBJECT) Supplier<AnirufRef> currentBinding, PerceptionMemory sounds,
            WakeSink wakeSink) {
        this.currentBinding = currentBinding;
        this.sounds = sounds;
        this.attention = new IdleGazeAttention(wakeSink);
    }

    /** A passive frame arrives after that tick's pulse commit and can affect the next decision. */
    @InfoMethod({VISION, OBSERVATION})
    public void observe(@InfoParam(EVIDENCE) PassiveVisionResult vision) {
        if (closed || binding == null || vision.getBinding() != binding || binding != currentBinding.get()
                || vision.getServerTick() != lastTick || !binding.dimensionKey().equals(vision.getDimension())) return;
        confirmTurn(lastTick, vision.getYaw(), vision.getPitch());
        var eye = point(vision.getEyePosition());
        var center = vision.getCenter().getObservations().stream().map(hit -> new IdleGazeEvidenceView(
                hit.getObservationId(), vision.getServerTick(), eye, vision.getYaw(),
                vision.getPitch(), hit.getAssociationKey(), null, range(hit.getRange()),
                null, null, hit.getType(), hit.getHostile(), point(hit.getHitPos()), point(hit.getVelocity()), null,
                null, null))
                .toList();
        attention.observe(new IdleGazeSnapshotParam(generation, vision.getDimension(), lastTick, List.of(
                source(IdleGazeSource.CENTER, vision.getVersion(), vision.getCenter().getCoverage(),
                        vision.getCenter().isTruncated(), center),
                impressions(vision, IdleGazeSource.PERIPHERAL, vision.getPeripheral()),
                impressions(vision, IdleGazeSource.INTUITION, vision.getIntuition()))));
    }

    @InfoMethod({VISION, SOUND, MOVEMENT, INTENTION})
    IdleGazeTickParam beginTick(@InfoParam(SUBJECT) AnirufRef ref, @InfoParam(SAMPLE_TICK) long tick,
            @InfoParam(EVIDENCE) EntityView view, @InfoParam(STATUS) boolean mayRest) {
        if (closed || ref != currentBinding.get()) return null;
        boolean newGeneration = binding != ref || tick < lastTick;
        boolean tickGap = tick - lastTick > 1;
        if (newGeneration) {
            reset();
            binding = ref;
            generation++;
        }
        lastTick = tick;
        var query = new IdleGazeQueryParam(generation, ref.dimensionKey(), tick);
        if (newGeneration || tickGap) attention.suggest(query); // Accept current publications after a discontinuity.
        confirmTurn(tick, view == null ? null : view.yaw(), view == null ? null : view.pitch());
        observeSounds();
        var suggestion = attention.suggest(query);
        var result = new IdleGazeTickParam();
        result.setGeneration(generation);
        result.setServerTick(tick);
        if (mayRest && suggestion != null) result.setSuggestion(motionSuggestion(suggestion));
        return result;
    }

    @InfoMethod({SOUND, OBSERVATION})
    private void observeSounds() {
        var snapshot = sounds.soundSnapshot(binding, lastTick, soundVersion);
        if (snapshot == null) return;
        soundVersion = snapshot.getVersion();
        var rows = snapshot.getObservations().stream().map(sound -> new IdleGazeEvidenceView(
                sound.getObservationId(), sound.getSampleTick(), point(sound.getEyePosition()), sound.getYaw(),
                sound.getPitch(), sound.getAssociationKey(), sector(sound.getSector()), range(sound.getRange()),
                null, null, null, null, null, null, sound.getSoundClass(),
                sound.getKind() == null ? null : sound.getKind().name(), sound.getRepeats())).toList();
        attention.observe(new IdleGazeSnapshotParam(generation, snapshot.getDimension(), lastTick, List.of(
                source(IdleGazeSource.SOUND, snapshot.getVersion(), snapshot.getCoverage(), snapshot.isTruncated(), rows))));
    }

    @InfoMethod({MOVEMENT, OUTCOME})
    void feedback(@InfoParam(RESULT) List<IdleGazeFeedbackResult> steps) {
        if (steps.isEmpty() || closed || binding == null || binding != currentBinding.get()) return;
        for (var step : steps) {
            if (step.getGeneration() != generation || step.getServerTick() != lastTick
                    || !binding.dimensionKey().equals(step.getDimension())) continue;
            var stage = IdleGazeStage.valueOf(step.getStage().name());
            var update = new IdleGazeFeedbackParam(step.getGeneration(), step.getDimension(), step.getServerTick(),
                    step.getGazeId(), step.isSuggested(), stage, step.getFromYaw(), step.getFromPitch(),
                    step.getExpectedYaw(), step.getExpectedPitch(), step.getObservedYaw(), step.getObservedPitch());
            attention.feedback(update);
            if (stage == IdleGazeStage.TURN_COMMITTED) pendingTurn = update;
        }
    }

    /** Same-tick passive pose or the next existing entity view can confirm a previously submitted LOOK. */
    @InfoMethod({MOVEMENT, OUTCOME})
    private void confirmTurn(@InfoParam(SAMPLE_TICK) long tick, @InfoParam(YAW) Float yaw, @InfoParam(PITCH) Float pitch) {
        var step = pendingTurn;
        if (step == null) return;
        if (tick - step.getServerTick() > 1) {
            pendingTurn = null;
        } else if (yaw != null && pitch != null) {
            pendingTurn = null;
            if (Math.abs(Mth.wrapDegrees(yaw - step.getExpectedYaw())) <= TURN_TOLERANCE
                    && Math.abs(pitch - step.getExpectedPitch()) <= TURN_TOLERANCE) {
                step.setObservedYaw(yaw);
                step.setObservedPitch(pitch);
                attention.feedback(step);
            }
        }
    }

    @InfoMethod({SELF, STATE})
    void clearBinding() {
        if (!closed) sounds.soundSnapshot(null, lastTick);
        reset();
    }

    @InfoMethod({SELF, STATE})
    private void reset() {
        attention.reset();
        binding = null;
        lastTick = -1;
        soundVersion = null;
        pendingTurn = null;
    }

    @Override
    @InfoMethod({SELF, STATE})
    public void close() {
        closed = true;
        reset();
    }

    @InfoMethod({VISION, OBSERVATION})
    private static IdleGazeSourceView impressions(@InfoParam(EVIDENCE) PassiveVisionResult vision,
            @InfoParam(SOURCE) IdleGazeSource source,
            @InfoParam(EVIDENCE) PassiveVisionResult.Source<PassiveVisionResult.Impression> frame) {
        var eye = point(vision.getEyePosition());
        var rows = frame.getObservations().stream().map(impression -> new IdleGazeEvidenceView(
                impression.getObservationId(), vision.getServerTick(), eye, vision.getYaw(), vision.getPitch(),
                impression.getAssociationKey(), sector(impression.getSector()), range(impression.getRange()),
                strength(impression.getStrength()), impression.getApproaching(), null, null, null,
                point(impression.getVelocity()), null, null, null))
                .toList();
        return source(source, vision.getVersion(), frame.getCoverage(), frame.isTruncated(), rows);
    }

    @InfoMethod({VISION, SOUND, OBSERVATION})
    private static IdleGazeSourceView source(@InfoParam(SOURCE) IdleGazeSource source, @InfoParam(IDENTITY) Long version,
            @InfoParam(LIMITATION) EvidenceCoverage coverage, @InfoParam(TRUNCATED) boolean truncated,
            @InfoParam(EVIDENCE) List<IdleGazeEvidenceView> rows) {
        return new IdleGazeSourceView(source, version, IdleGazeCoverage.valueOf(coverage.name()), truncated, rows);
    }

    @InfoMethod({MOVEMENT, INTENTION})
    private static IdleGazeSuggestionParam motionSuggestion(@InfoParam(GOAL) IdleGazeSuggestionResult suggestion) {
        var result = new IdleGazeSuggestionParam();
        result.setGeneration(suggestion.getGeneration());
        result.setSuggestionId(suggestion.getSuggestionId());
        result.setAvailableTick(suggestion.getAvailableTick());
        result.setExpiresTick(suggestion.getExpiresTick());
        result.setTarget(IdleGazeTarget.valueOf(suggestion.getTarget().name()));
        var point = suggestion.getHitPos();
        if (point != null) result.setHitPos(VecCoords.of(point.x(), point.y(), point.z()));
        var sector = suggestion.getSector();
        if (sector != null) result.setSector(IdleGazeSector.valueOf(sector.name()));
        result.setInterruptPause(suggestion.isInterruptPause());
        result.setDwellTicks(suggestion.getDwellTicks());
        result.setReturnStyle(IdleGazeReturnStyle.valueOf(suggestion.getReturnStyle().name()));
        return result;
    }

    @InfoMethod({ENVIRONMENT, OBSERVATION})
    private static Vec3d point(@InfoParam(POSITION) VecCoords point) {
        return point == null ? null : Vec3d.of(point.x(), point.y(), point.z());
    }

    @InfoMethod({ENVIRONMENT, OBSERVATION})
    private static mcbot.attention.gaze.enums.IdleGazeSector sector(@InfoParam(DIRECTION) WorldSector sector) {
        return sector == null ? null : mcbot.attention.gaze.enums.IdleGazeSector.valueOf(sector.name());
    }

    @InfoMethod({ENVIRONMENT, OBSERVATION})
    private static IdleGazeRange range(@InfoParam(RANGE) EvidenceRange range) {
        return range == null ? null : IdleGazeRange.valueOf(range.name());
    }

    @InfoMethod({ENVIRONMENT, OBSERVATION})
    private static IdleGazeStrength strength(@InfoParam(CONFIDENCE) EvidenceStrength strength) {
        return strength == null ? null : IdleGazeStrength.valueOf(strength.name());
    }
}
