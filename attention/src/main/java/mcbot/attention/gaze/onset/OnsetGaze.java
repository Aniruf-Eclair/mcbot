package mcbot.attention.gaze.onset;

import mcbot.attention.gaze.GazeCandidate;
import mcbot.attention.gaze.GazeHabituation;
import mcbot.attention.gaze.domain.GazeOffer;

/** Exogenous onset producers (visual still-to-move and transient sound). */
public final class OnsetGaze {
    private OnsetGaze() {}

    public static GazeOffer visual(GazeCandidate candidate, long tick, GazeHabituation habituation) {
        return VisualOnset.offer(candidate, tick, habituation);
    }

    public static GazeOffer sound(GazeCandidate candidate, long tick, GazeHabituation habituation) {
        return SoundOnset.offer(candidate, tick, habituation);
    }
}