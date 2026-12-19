package mcbot.attention.gaze.onset;

import static mcbot.attention.gaze.constant.IdleGazeLimits.*;
import static mcbot.attention.gaze.enums.IdleGazeRange.*;
import static mcbot.attention.gaze.enums.IdleGazeSource.SOUND;

import mcbot.attention.gaze.GazeCandidate;
import mcbot.attention.gaze.GazeEvidence;
import mcbot.attention.gaze.GazeHabituation;
import mcbot.attention.gaze.domain.GazeOffer;

public final class SoundOnset {
    private static final int MIN_SCORE = 9;

    private SoundOnset() {}

    static GazeOffer offer(GazeCandidate candidate, long tick, GazeHabituation habituation) {
        if (candidate.getAvailableTick() > tick || candidate.getConsumedAt() >= 0) return null;
        var sample = candidate.getSamples()[SOUND.ordinal()];
        if (sample == null || !sample.live(tick) || !sample.isTransientKind() || sample.isLoopKind()) return null;
        if (candidate.getSoundOnsetTick() < 0 || tick - candidate.getSoundOnsetTick() >= SOUND_TICKS) return null;
        int score = habituation.adjustScore(sample, score(sample, tick), tick);
        if (score < MIN_SCORE) return null;
        return new GazeOffer(candidate.getId(), score + 64, true, false);
    }

    public static String habituationKey(GazeEvidence sample) {
        return GazeHabituation.identityKey(sample);
    }

    private static int score(GazeEvidence sample, long tick) {
        int weight = 19;
        if (sample.getRange() == CLOSE) weight += 7;
        else if (sample.getRange() == NEAR) weight += 4;
        return weight - (int) ((tick - sample.getSampleTick()) / 5);
    }
}