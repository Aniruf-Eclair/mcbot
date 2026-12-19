package mcbot.attention.gaze;

import static mcbot.attention.gaze.constant.IdleGazeLimits.*;
import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.util.LinkedHashMap;
import mcbot.attention.gaze.enums.IdleGazeRange;
import mcbot.attention.gaze.enums.IdleGazeSector;
import mcbot.attention.gaze.enums.IdleGazeSource;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.spatial.Vec3d;

/** Bounded, tick-expiring onset habituation keyed by stable evidence identity rather than candidate id. */
public final class GazeHabituation {
    private static final class State {
        long epoch;
        int count;
        long lastTick;
        Vec3d point;
        IdleGazeSector sector;
        IdleGazeRange range;
    }

    private final LinkedHashMap<String, State> states = new LinkedHashMap<>(64, 0.75f, true);
    private long nextEpoch;

    @InfoMethod({VISION, SOUND, OBSERVATION})
    public static String identityKey(@InfoParam(EVIDENCE) GazeEvidence sample) {
        if (sample.getKey() != null) return "key:" + sample.getKey();
        if (sample.getSource() == IdleGazeSource.SOUND) {
            if (sample.getSoundClassKey() != null) return "sound:" + sample.getSoundClassKey();
            if (sample.getSoundKind() != null && sample.getSector() != null) {
                return "sound:" + sample.getSoundKind() + "@" + sample.getSector().name();
            }
            return null;
        }
        if (sample.getType() != null && sample.getSector() != null) {
            return "visual:" + sample.getType() + "@" + sample.getSector().name();
        }
        return null;
    }

    @InfoMethod({VISION, SOUND, EVENT, MEMORY})
    public void record(@InfoParam(EVIDENCE) GazeEvidence sample, @InfoParam(SAMPLE_TICK) long tick) {
        String key = identityKey(sample);
        if (key == null) return;
        State prior = active(key, tick);
        boolean meaningful = prior != null && meaningfulChange(prior, sample);
        if (prior == null || meaningful || exempt(sample)) {
            prior = new State();
            prior.epoch = ++nextEpoch;
            states.put(key, prior);
            prior.count = 1;
        } else {
            prior.count++;
        }
        prior.lastTick = tick;
        if (sample.getPoint() != null) prior.point = sample.getPoint();
        if (sample.getSector() != null) prior.sector = sample.getSector();
        if (sample.getRange() != null) prior.range = sample.getRange();
        while (states.size() > MAX_HABITUATION_ENTRIES) {
            var eldest = states.keySet().iterator();
            if (!eldest.hasNext()) break;
            eldest.next();
            eldest.remove();
        }
    }

    @InfoMethod({VISION, SOUND, ASSESSMENT, MEMORY})
    public int adjustScore(@InfoParam(EVIDENCE) GazeEvidence sample, @InfoParam(PRIORITY) int base,
            @InfoParam(SAMPLE_TICK) long tick) {
        if (base <= 0 || exempt(sample)) return base;
        String key = identityKey(sample);
        State state = key == null ? null : active(key, tick);
        if (state == null || state.count <= 1) return base;
        int penalty = Math.min(base, (state.count - 1) * HABITUATION_SCORE_PENALTY);
        return base - penalty;
    }

    @InfoMethod({VISION, SOUND, ASSESSMENT, MEMORY})
    public long epoch(@InfoParam(EVIDENCE) GazeEvidence sample, @InfoParam(SAMPLE_TICK) long tick) {
        String key = identityKey(sample);
        if (key == null) return 0;
        State state = active(key, tick);
        return state == null ? 0 : state.epoch;
    }

    @InfoMethod({MEMORY})
    public void expire(@InfoParam(SAMPLE_TICK) long tick) {
        var iterator = states.entrySet().iterator();
        while (iterator.hasNext()) {
            var state = iterator.next().getValue();
            if (tick < state.lastTick || tick - state.lastTick >= HABITUATION_TICKS) iterator.remove();
        }
    }

    public void clear() {
        states.clear();
        nextEpoch = 0;
    }

    private State active(String key, long tick) {
        State state = states.get(key);
        if (state == null) return null;
        if (tick < state.lastTick || tick - state.lastTick >= HABITUATION_TICKS) {
            states.remove(key);
            return null;
        }
        return state;
    }

    private static boolean exempt(GazeEvidence sample) {
        return sample.isPlayer() || sample.isHostile() || sample.isApproach() || sample.urgent();
    }

    private static boolean meaningfulChange(State prior, GazeEvidence sample) {
        if (prior.range != null && sample.getRange() != null
                && sample.getRange().ordinal() < prior.range.ordinal()) return true;
        if (prior.point != null && sample.getPoint() != null
                && prior.point.distanceToSqr(sample.getPoint()) >= HABITUATION_DISPLACEMENT_SQUARED) return true;
        return (prior.point == null || sample.getPoint() == null)
                && prior.sector != null && sample.getSector() != null && prior.sector != sample.getSector();
    }
}
