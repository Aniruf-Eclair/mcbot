package mcbot.attention.gaze.onset;

import static mcbot.attention.gaze.constant.IdleGazeLimits.*;
import static mcbot.attention.gaze.enums.IdleGazeRange.*;
import static mcbot.attention.gaze.enums.IdleGazeSource.SOUND;
import static mcbot.attention.gaze.enums.IdleGazeStrength.*;

import mcbot.attention.gaze.GazeCandidate;
import mcbot.attention.gaze.GazeEvidence;
import mcbot.attention.gaze.GazeHabituation;
import mcbot.attention.gaze.domain.GazeOffer;

final class VisualOnset {
    private static final int MIN_SCORE = 9;

    private VisualOnset() {}

    static GazeOffer offer(GazeCandidate candidate, long tick, GazeHabituation habituation) {
        if (candidate.getAvailableTick() > tick || !onsetActive(candidate, tick)) return null;
        int score = onsetScore(candidate, tick, habituation);
        if (score < MIN_SCORE) return null;
        return new GazeOffer(candidate.getId(), score + 64, true, false);
    }

    private static boolean onsetActive(GazeCandidate candidate, long tick) {
        long onset = candidate.getVisualOnsetTick();
        if (onset < 0) return false;
        if (candidate.getConsumedAt() < 0) return tick - onset < VISUAL_TICKS;
        if (onset < candidate.getConsumedAt() || onset - candidate.getConsumedAt() < RENEW_TICKS) return false;
        return tick - onset < VISUAL_TICKS;
    }

    private static int onsetScore(GazeCandidate candidate, long tick, GazeHabituation habituation) {
        int best = 0;
        for (var sample : candidate.getSamples()) {
            if (sample == null || !sample.live(tick) || sample.getSource() == SOUND) continue;
            if (sample.getSampleTick() < candidate.getVisualOnsetTick()) continue;
            best = Math.max(best, habituation.adjustScore(sample, weight(sample, tick), tick));
        }
        return best;
    }

    private static int weight(GazeEvidence sample, long tick) {
        int weight = switch (sample.getSource()) {
            case CENTER -> 16;
            case PERIPHERAL -> 12;
            case INTUITION -> 9;
            case SOUND -> 0;
        };
        if (sample.isPlayer()) weight += 6;
        if (sample.isHostile()) weight += 4;
        if (sample.getRange() == CLOSE) weight += 7;
        else if (sample.getRange() == NEAR) weight += 4;
        if (sample.getStrength() == STRONG) weight += 2;
        return weight - (int) ((tick - sample.getSampleTick()) / 5);
    }
}