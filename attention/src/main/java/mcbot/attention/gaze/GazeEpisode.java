package mcbot.attention.gaze;

import static mcbot.attention.gaze.constant.IdleGazeLimits.GAZE_GUARD_TICKS;
import static mcbot.attention.gaze.enums.IdleGazeSource.SOUND;
import static mcbot.attention.gaze.enums.IdleGazeStage.*;

import mcbot.attention.gaze.domain.IdleGazeFeedbackParam;
import mcbot.attention.gaze.enums.IdleGazeSector;
import mcbot.attention.gaze.enums.IdleGazeStage;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

final class GazeEpisode {
    final long id;
    final boolean suggested;
    final GazeCandidate candidate;
    final long started;
    final IdleGazeSector intendedSector;
    long lastTick = -1;
    long latestTurnTick = -1;
    IdleGazeStage stage;
    IdleGazeSector observedSector;

    GazeEpisode(long id, boolean suggested, GazeCandidate candidate, long started, IdleGazeSector intendedSector) {
        this.id = id;
        this.suggested = suggested;
        this.candidate = candidate;
        this.started = started;
        this.intendedSector = intendedSector;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    boolean update(@InfoParam(ParamTag.RESULT) IdleGazeFeedbackParam feedback) {
        var next = feedback.getStage();
        long tick = feedback.getServerTick();
        if (tick < lastTick || stage == COMPLETED || stage == YIELDED
                || stage != null && next == ACCEPTED) return false;
        lastTick = tick;
        stage = next;
        if (next == TURN_COMMITTED) latestTurnTick = tick;
        if (next == TURN_COMMITTED || next == ARRIVED || next == YIELDED) observedSector = null;
        if (confirmed(feedback)) observedSector = GazeEvidence.bearing(feedback.getObservedYaw());
        return true;
    }

    private static boolean confirmed(IdleGazeFeedbackParam step) {
        if (!GazeEvidence.finite(step.getObservedYaw()) || !GazeEvidence.finite(step.getObservedPitch())) return false;
        if (step.getExpectedYaw() == null && step.getExpectedPitch() == null) return step.getStage() == ARRIVED;
        return GazeEvidence.finite(step.getExpectedYaw()) && GazeEvidence.finite(step.getExpectedPitch())
                && GazeEvidence.matchingPose(step.getExpectedYaw(), step.getExpectedPitch(),
                        step.getObservedYaw(), step.getObservedPitch());
    }

    boolean overlaps(GazeEvidence sample) {
        if (sample.getSource() == SOUND || sample.getSampleTick() < started
                || sample.getSampleTick() - lastTick >= GAZE_GUARD_TICKS) return false;
        if (candidate != null && candidate.key != null && sample.getKey() != null) {
            return candidate.key.equals(sample.getKey());
        }
        return candidate != null && candidate.compatibleRange(sample)
                && (candidate.type == null || sample.getType() == null || candidate.type.equals(sample.getType()))
                && (GazeEvidence.adjacent(sample.getSector(), observedSector)
                || GazeEvidence.adjacent(sample.getSector(), intendedSector));
    }
}
