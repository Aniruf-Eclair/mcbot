package mcbot.attention.gaze.sustain;

import static mcbot.attention.gaze.constant.IdleGazeLimits.*;
import static mcbot.attention.gaze.enums.IdleGazeRange.*;
import static mcbot.attention.gaze.enums.IdleGazeSource.*;
import static mcbot.attention.gaze.enums.IdleGazeStrength.*;

import mcbot.attention.gaze.GazeCandidate;
import mcbot.attention.gaze.GazeEvidence;
import mcbot.attention.gaze.domain.GazeOffer;

public final class SustainedGaze {
    private static final int MIN_SCORE = 9;

    private SustainedGaze() {}

    public static GazeOffer offer(GazeCandidate candidate, long tick) {
        if (candidate.getAvailableTick() > tick || candidate.getConsumedAt() >= 0) return null;
        int priority = priority(candidate, tick);
        if (priority == 0) return null;
        return new GazeOffer(candidate.getId(), priority, urgent(candidate, tick), true);
    }

    public static int score(GazeCandidate candidate, long tick) {
        int best = 0;
        int sources = 0;
        for (var sample : candidate.getSamples()) {
            if (sample == null || !sample.live(tick)) continue;
            sources++;
            best = Math.max(best, weight(sample, candidate, tick));
        }
        return best == 0 ? 0 : best + 2 * (sources - 1);
    }

    public static GazeEvidence aim(GazeCandidate candidate, long tick) {
        int score = 0;
        GazeEvidence best = null;
        for (var sample : candidate.getSamples()) {
            if (sample == null || !sample.live(tick)) continue;
            int weight = weight(sample, candidate, tick);
            if (weight > score) {
                score = weight;
                best = sample;
            }
        }
        return best;
    }

    public static int priority(GazeCandidate candidate, long tick) {
        if (candidate.getConsumedAt() >= 0) return 0;
        int score = score(candidate, tick);
        return score < MIN_SCORE ? 0 : urgent(candidate, tick) ? score + 64 : score;
    }

    public static boolean urgent(GazeCandidate candidate, long tick) {
        for (var sample : candidate.getSamples()) {
            if (sample != null && sample.live(tick) && sample.urgent()) return true;
        }
        return false;
    }

    private static int weight(GazeEvidence sample, GazeCandidate candidate, long tick) {
        int weight = 0;
        if (sample.getSource() == SOUND) {
            if (sample.isTransientKind() || sample.isLoopKind()) return 0;
            if (sample.getRange() == CLOSE) weight = 9;
            if (weight > 0 && sample.isStep()) weight += Math.min(2, sample.getRepeats() - 1);
        } else if (sample.isApproach() || sample.hasVelocity()
                || sample.getSource() == CENTER && candidate.isMeasuredPointMotion()) {
            weight = switch (sample.getSource()) {
                case CENTER -> 16;
                case PERIPHERAL -> 12;
                case INTUITION -> 9;
                case SOUND -> 0;
            };
            if (sample.isApproach()) weight += 5;
            if (sample.isPlayer()) weight += 6;
            if (sample.isHostile()) weight += 4;
        }
        if (weight == 0) return 0;
        if (sample.getRange() == CLOSE) weight += 7;
        else if (sample.getRange() == NEAR) weight += 4;
        if (sample.getStrength() == STRONG) weight += 2;
        return weight - (int) ((tick - sample.getSampleTick()) / 5);
    }
}