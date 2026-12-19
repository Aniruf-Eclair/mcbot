package mcbot.attention.gaze;

import static mcbot.attention.gaze.constant.IdleGazeLimits.*;
import static mcbot.attention.gaze.enums.IdleGazeRange.*;
import static mcbot.attention.gaze.enums.IdleGazeSource.*;

import java.util.Objects;
import mcbot.attention.gaze.enums.IdleGazeSource;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

public final class GazeCandidate {
    private static final double POINT_MOVEMENT_SQUARED = 0.09;
    private static final double RENEW_DISPLACEMENT = 1.0;

    final GazeEvidence[] samples = new GazeEvidence[IdleGazeSource.values().length];
    long id;
    long availableTick;
    long lastSampleTick;
    long consumedAt = -1;
    String key;
    String type;
    String identity;
    GazeEvidence latest;
    GazeEvidence acceptedAim;
    long acceptedAt;
    double motionSinceAcceptance;
    boolean measuredPointMotion;
    long changeTick = -1;
    long visualOnsetTick = -1;
    long soundOnsetTick = -1;

    GazeCandidate(long id, long publishedAt) {
        offer(id, publishedAt);
    }

    public long getId() {
        return id;
    }

    public long getAvailableTick() {
        return availableTick;
    }

    public String getIdentity() {
        return identity;
    }

    public long getConsumedAt() {
        return consumedAt;
    }

    public long getVisualOnsetTick() {
        return visualOnsetTick;
    }

    public long getSoundOnsetTick() {
        return soundOnsetTick;
    }

    public GazeEvidence[] getSamples() {
        return samples;
    }

    public boolean isMeasuredPointMotion() {
        return measuredPointMotion;
    }

    void offer(long id, long tick) {
        this.id = id;
        availableTick = tick;
        consumedAt = -1;
        changeTick = -1;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    void consume(@InfoParam(ParamTag.SAMPLE_TICK) long tick, @InfoParam(ParamTag.TARGET) GazeEvidence aim) {
        consumedAt = tick;
        acceptedAim = aim;
        acceptedAt = tick;
        motionSinceAcceptance = 0;
        changeTick = -1;
        visualOnsetTick = -1;
        soundOnsetTick = -1;
    }

    int match(GazeEvidence sample) {
        if (key != null && sample.getKey() != null) return key.equals(sample.getKey()) ? 4 : 0;
        if (sample.getSampleTick() - lastSampleTick >= SOUND_TICKS
                || !GazeEvidence.adjacent(latest.getSector(), sample.getSector())
                || type != null && sample.getType() != null && !type.equals(sample.getType())) return 0;
        if (!compatibleRange(sample)) return 0;
        return latest.getSector() == sample.getSector() ? 2 : 1;
    }

    boolean compatibleRange(GazeEvidence sample) {
        var a = latest.getRange();
        var b = sample.getRange();
        return a == null || b == null || Math.abs(a.ordinal() - b.ordinal()) <= 1;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.SOUND, MethodTag.OBSERVATION})
    boolean update(@InfoParam(ParamTag.EVIDENCE) GazeEvidence sample, boolean newSound,
            @InfoParam(ParamTag.SAMPLE_TICK) long latestTurnTick, GazeHabituation habituation) {
        int index = sample.getSource().ordinal();
        var prior = samples[index];
        if (prior != null && (sample.getSampleTick() < prior.getSampleTick()
                || sample.getSampleTick() == prior.getSampleTick()
                && (prior.getId() == sample.getId() || sample.getSource() != SOUND))) return false;
        samples[index] = sample;
        if (sample.getKey() != null) key = sample.getKey();
        if (sample.getType() != null) type = sample.getType();
        String sampleIdentity = GazeHabituation.identityKey(sample);
        if (sampleIdentity != null) identity = sampleIdentity;
        if (latest == null || sample.getSampleTick() >= lastSampleTick) {
            latest = sample;
            lastSampleTick = sample.getSampleTick();
        }

        if (sample.getSource() == CENTER) {
            double displacement = pointDisplacement(prior, sample, latestTurnTick);
            measuredPointMotion = displacement >= POINT_MOVEMENT_SQUARED;
            if (consumedAt >= 0 && measuredPointMotion) motionSinceAcceptance += Math.sqrt(displacement);
        }
        boolean live = consumedAt < 0 || sample.getSampleTick() >= consumedAt;
        if (sample.getSource() == SOUND && newSound && sample.isTransientKind()) {
            soundOnsetTick = sample.getSampleTick();
            if (live) habituation.record(sample, sample.getSampleTick());
        }
        if (prior != null && sample.getSource() != SOUND && visualStarted(prior, sample, latestTurnTick)) {
            visualOnsetTick = sample.getSampleTick();
            if (live) habituation.record(sample, sample.getSampleTick());
        }
        if (consumedAt < 0 || sample.getSampleTick() < consumedAt) return false;
        if (newSound) return true;
        if (prior != null && sample.getSource() != SOUND
                && (strongerApproach(prior, sample) || motionSinceAcceptance >= RENEW_DISPLACEMENT)) {
            changeTick = sample.getSampleTick();
        }
        return changeTick >= consumedAt && sample.getSampleTick() - changeTick < VISUAL_TICKS
                && sample.getSampleTick() - consumedAt >= RENEW_TICKS;
    }

    private boolean visualStarted(GazeEvidence before, GazeEvidence after, long latestTurnTick) {
        if (before.getVelocity() != null && !before.hasVelocity() && after.hasVelocity()) return true;
        if (after.getSource() != CENTER || before.hasVelocity()) return false;
        return pointDisplacement(before, after, latestTurnTick) >= POINT_MOVEMENT_SQUARED;
    }

    private double pointDisplacement(GazeEvidence before, GazeEvidence after, long latestTurnTick) {
        if (before == null || after.getKey() == null || !Objects.equals(before.getKey(), after.getKey())
                || after.getSampleTick() - before.getSampleTick() >= VISUAL_TICKS || !after.samePose(before)
                || before.getSampleTick() <= latestTurnTick && latestTurnTick <= after.getSampleTick()) return 0;
        return after.getPoint().distanceToSqr(before.getPoint());
    }

    private static boolean strongerApproach(GazeEvidence before, GazeEvidence after) {
        if (!after.isApproach()) return false;
        if (Boolean.FALSE.equals(before.getApproaching())) return true;
        var range = after.getRange();
        var oldRange = before.getRange();
        return before.isApproach() && range != null && oldRange != null && range.ordinal() < oldRange.ordinal()
                && after.getEyes().distanceToSqr(before.getEyes()) <= 0.04;
    }

    GazeEvidence center(GazeEvidence aim, long tick) {
        if (aim.getSource() == CENTER) return aim;
        var sample = samples[CENTER.ordinal()];
        if (sample == null || !sample.live(tick)) return null;
        if (sample.getKey() != null && sample.getKey().equals(aim.getKey())) return sample;
        return sample.getType() != null && sample.getType().equals(aim.getType())
                && sample.getSector() == aim.getSector() && sample.getRange() == aim.getRange() ? sample : null;
    }

    int score(long tick) {
        return mcbot.attention.gaze.sustain.SustainedGaze.score(this, tick);
    }
}