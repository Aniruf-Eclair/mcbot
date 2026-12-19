package mcbot.attention.gaze;

import static mcbot.attention.gaze.constant.IdleGazeLimits.*;
import static mcbot.attention.gaze.enums.IdleGazeCoverage.*;
import static mcbot.attention.gaze.enums.IdleGazeReturnStyle.*;
import static mcbot.attention.gaze.enums.IdleGazeStage.ACCEPTED;
import static mcbot.attention.gaze.enums.IdleGazeTarget.*;
import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import lombok.extern.slf4j.Slf4j;
import java.util.HashSet;
import mcbot.attention.gaze.domain.GazeOffer;
import mcbot.attention.gaze.domain.IdleGazeFeedbackParam;
import mcbot.attention.gaze.onset.OnsetGaze;
import mcbot.attention.gaze.sustain.SustainedGaze;
import mcbot.attention.gaze.domain.IdleGazeQueryParam;
import mcbot.attention.gaze.domain.IdleGazeSnapshotParam;
import mcbot.attention.gaze.domain.IdleGazeSourceView;
import mcbot.attention.gaze.domain.IdleGazeSuggestionResult;
import mcbot.attention.gaze.enums.IdleGazeSource;
import mcbot.attention.wake.WakeSink;
import mcbot.attention.wake.source.GazeWakeController;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;

/** Server-thread state for one idle-gaze session. All inputs are detached observations and Motion outcomes. */
@Slf4j
public final class IdleGazeAttention {
    private static final int SOURCE_COUNT = IdleGazeSource.values().length;
    private static final int SOUND_ID_LIMIT = SOUND_TICKS * EVIDENCE_PER_SOURCE;
    private static final int WAKE_EVIDENCE_LIMIT = 128;
    private final long[] versions = new long[SOURCE_COUNT];
    private final ArrayList<GazeCandidate> candidates = new ArrayList<>(MAX_CANDIDATES);
    private final LinkedHashMap<Long, Long> soundIds = new LinkedHashMap<>(SOUND_ID_LIMIT, 0.75f, true);
    private final GazeDiagnostics diagnostics = new GazeDiagnostics();

    private long generation = -1;
    private long highestGeneration = -1;
    private String dimension;
    private long queryTick = -1;
    private long latestPublication = -1;
    private long nextId = 1;
    private long lastLoggedId;
    private long latestTurnTick = -1;
    private GazeEpisode gaze;
    private final GazeHabituation habituation = new GazeHabituation();
    private final GazeWakeController wakeController;
    private String lastWakeKey;

    public IdleGazeAttention() {
        this(null);
    }

    public IdleGazeAttention(WakeSink wakeSink) {
        Arrays.fill(versions, -1);
        this.wakeController = wakeSink == null ? null : new GazeWakeController(wakeSink);
    }

    @InfoMethod({VISION, SOUND, OBSERVATION})
    public void observe(@InfoParam(EVIDENCE) IdleGazeSnapshotParam snapshot) {
        if (snapshot == null || !valid(snapshot.getGeneration(), snapshot.getDimension(), snapshot.getServerTick())) return;
        long tick = snapshot.getServerTick();
        if (generation < 0 && highestGeneration < 0) bind(snapshot.getGeneration(), snapshot.getDimension());
        if (!matches(snapshot.getGeneration(), snapshot.getDimension()) || tick < latestPublication
                || queryTick >= 0 && (tick - queryTick > 1 || queryTick - tick >= SOUND_TICKS)
                || snapshot.getSources() == null) return;
        long start = diagnostics.start();
        latestPublication = tick;
        expire(tick);
        int count = 0;
        var sources = snapshot.getSources();
        for (int i = 0; i < Math.min(SOURCE_COUNT, sources.size()); i++) {
            count += read(sources.get(i), tick);
        }
        diagnostics.published(tick, count);
        diagnostics.finish(start);
    }

    @InfoMethod({VISION, SOUND, MOVEMENT, INTENTION})
    public IdleGazeSuggestionResult suggest(@InfoParam(SUBJECT) IdleGazeQueryParam query) {
        if (query == null || !valid(query.getGeneration(), query.getDimension(), query.getServerTick())
                || query.getGeneration() < highestGeneration) return null;
        long start = diagnostics.start();
        long tick = query.getServerTick();
        if (!matches(query.getGeneration(), query.getDimension())
                || tick < queryTick || queryTick < 0 && tick < latestPublication) {
            reset();
            bind(query.getGeneration(), query.getDimension());
        }
        queryTick = tick;
        expire(tick);
        var suggestion = pick(tick);
        diagnostics.finish(start);
        diagnostics.report(tick);
        return suggestion;
    }

    @InfoMethod({MOVEMENT, OUTCOME})
    public void feedback(@InfoParam(RESULT) IdleGazeFeedbackParam feedback) {
        if (feedback == null || feedback.getGeneration() == null || feedback.getServerTick() == null
                || !matches(feedback.getGeneration(), feedback.getDimension()) || feedback.getGazeId() == null
                || feedback.getGazeId() < 0 || feedback.getStage() == null) return;
        long tick = feedback.getServerTick();
        if (queryTick < 0 || tick < 0 || tick - queryTick > 1 || queryTick - tick >= GAZE_GUARD_TICKS) return;
        if (feedback.getStage() == ACCEPTED) {
            if (gaze != null && (tick < gaze.lastTick
                    || gaze.id == feedback.getGazeId() && gaze.suggested == feedback.isSuggested())) return;
            GazeCandidate accepted = null;
            GazeEvidence aim = null;
            if (feedback.isSuggested()) {
                accepted = candidate(feedback.getGazeId());
                if (accepted == null || accepted.availableTick > tick) return;
                aim = pickAim(accepted, tick);
                if (aim == null) return;
                var point = accepted.center(aim, tick);
                if (point != null) aim = point;
                accepted.consume(tick, aim);
            }
            gaze = new GazeEpisode(feedback.getGazeId(), feedback.isSuggested(), accepted, tick,
                    aim == null ? null : aim.getSector());
        }
        if (gaze != null && gaze.id == feedback.getGazeId() && gaze.suggested == feedback.isSuggested()
                && gaze.update(feedback)) {
            latestTurnTick = Math.max(latestTurnTick, gaze.latestTurnTick);
            log.debug("idle_gaze event=feedback generation={} id={} suggested={} tick={} stage={} observed_sector={}",
                    generation, gaze.id, gaze.suggested, tick, gaze.stage, gaze.observedSector);
        }
    }

    @InfoMethod({VISION, SOUND, MOVEMENT, STATE})
    public void reset() {
        if (generation >= 0) log.debug("idle_gaze event=attention_reset generation={} tick={}", generation, queryTick);
        generation = -1;
        dimension = null;
        queryTick = -1;
        latestPublication = -1;
        latestTurnTick = -1;
        gaze = null;
        lastWakeKey = null;
        candidates.clear();
        soundIds.clear();
        habituation.clear();
        Arrays.fill(versions, -1);
        diagnostics.reset();
    }

    private void bind(long newGeneration, String newDimension) {
        generation = newGeneration;
        highestGeneration = Math.max(highestGeneration, generation);
        dimension = newDimension;
    }

    private boolean matches(long inputGeneration, String inputDimension) {
        return generation >= 0 && inputGeneration == generation && dimension.equals(inputDimension);
    }

    private static boolean valid(Long generation, String dimension, Long tick) {
        return generation != null && generation >= 0 && dimension != null && !dimension.isBlank()
                && tick != null && tick >= 0 && tick <= Long.MAX_VALUE - MEMORY_TICKS;
    }

    @InfoMethod({VISION, SOUND, OBSERVATION})
    private int read(@InfoParam(EVIDENCE) IdleGazeSourceView batch, @InfoParam(SAMPLE_TICK) long tick) {
        if (batch == null || batch.getSource() == null || batch.getVersion() == null || batch.getCoverage() == null) {
            return 0;
        }
        int source = batch.getSource().ordinal();
        if (batch.getVersion() <= versions[source]) return 0;
        versions[source] = batch.getVersion();
        var rows = batch.getEvidence();
        int size = rows == null ? 0 : rows.size();
        diagnostics.coverage(batch.getCoverage(), batch.isTruncated() || size > EVIDENCE_PER_SOURCE);
        if (batch.getCoverage() == SKIPPED) return 0;
        int count = Math.min(size, EVIDENCE_PER_SOURCE);
        for (int i = 0; i < count; i++) {
            var evidence = GazeEvidence.read(batch.getSource(), rows.get(i), tick);
            if (evidence != null) ingest(evidence, tick);
        }
        return count;
    }

    @InfoMethod({VISION, SOUND, MEMORY})
    private void ingest(@InfoParam(EVIDENCE) GazeEvidence sample, @InfoParam(SAMPLE_TICK) long tick) {
        boolean newSound = sample.getSource() == IdleGazeSource.SOUND && rememberSound(sample, tick);
        GazeCandidate candidate = find(sample);
        if (candidate == null) {
            if (sample.getSource() == IdleGazeSource.SOUND && !newSound) return;
            candidate = new GazeCandidate(nextId++, tick);
            candidate.update(sample, newSound, latestTurnTick, habituation);
            admit(candidate, tick);
        } else if (candidate.update(sample, newSound, latestTurnTick, habituation)) {
            candidate.offer(nextId++, tick);
        }
    }

    private boolean rememberSound(GazeEvidence sample, long tick) {
        Long previous = soundIds.put(sample.getId(), tick);
        if (soundIds.size() > SOUND_ID_LIMIT) {
            var oldest = soundIds.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
        return previous == null;
    }

    private GazeCandidate candidate(long id) {
        for (var candidate : candidates) {
            if (candidate.id == id) return candidate;
        }
        return null;
    }

    private GazeCandidate find(GazeEvidence sample) {
        int best = 0;
        GazeCandidate match = null;
        for (var candidate : candidates) {
            var heard = candidate.samples[IdleGazeSource.SOUND.ordinal()];
            if (sample.getSource() == IdleGazeSource.SOUND && heard != null && heard.getId() == sample.getId()) {
                return candidate;
            }
            int score = candidate.match(sample);
            if (score < 4 && gaze != null && gaze.candidate == candidate && gaze.overlaps(sample)) {
                score = Math.max(score, 3);
            }
            if (score > best) {
                match = candidate;
                best = score;
            }
        }
        return match;
    }

    private void admit(GazeCandidate incoming, long tick) {
        if (candidates.size() < MAX_CANDIDATES) {
            candidates.add(incoming);
            return;
        }
        int lowest = 0;
        int value = Integer.MAX_VALUE;
        for (int i = 0; i < candidates.size(); i++) {
            var existing = candidates.get(i);
            if (existing.consumedAt >= 0 && tick - existing.lastSampleTick < SOUND_TICKS) continue;
            int retention = existing.score(tick) + (existing.consumedAt >= 0 ? 12 : 0);
            if (retention < value || retention == value
                    && existing.lastSampleTick < candidates.get(lowest).lastSampleTick) {
                lowest = i;
                value = retention;
            }
        }
        if (incoming.score(tick) > value || value == 0 && candidates.get(lowest).lastSampleTick < tick) {
            candidates.set(lowest, incoming);
        }
    }

    private void expire(long tick) {
        candidates.removeIf(candidate -> tick - candidate.lastSampleTick >= MEMORY_TICKS);
        var remembered = soundIds.values().iterator();
        while (remembered.hasNext() && tick - remembered.next() >= SOUND_TICKS) remembered.remove();
        habituation.expire(tick);
    }

    @InfoMethod({VISION, SOUND, MOVEMENT, INTENTION})
    private IdleGazeSuggestionResult pick(@InfoParam(SAMPLE_TICK) long tick) {
        var offers = new ArrayList<GazeOffer>();
        var onsetIds = new HashSet<Long>();
        for (var candidate : candidates) {
            var visual = OnsetGaze.visual(candidate, tick, habituation);
            if (visual != null) {
                offers.add(visual);
                onsetIds.add(candidate.id);
            }
            var sound = OnsetGaze.sound(candidate, tick, habituation);
            if (sound != null) {
                offers.add(sound);
                onsetIds.add(candidate.id);
            }
            var sustained = SustainedGaze.offer(candidate, tick);
            if (sustained != null && !onsetIds.contains(candidate.id)) offers.add(sustained);
        }
        GazeOffer winner = null;
        int best = 0;
        for (var offer : offers) {
            var candidate = candidate(offer.getSuggestionId());
            if (candidate == null) continue;
            if (offer.isSustained() && sameBackground(candidate, tick)) continue;
            int score = offer.getScore();
            if (score > best || score == best && (winner == null || offer.getSuggestionId() < winner.getSuggestionId())) {
                winner = offer;
                best = score;
            }
        }
        if (winner == null) return null;

        var selected = candidate(winner.getSuggestionId());
        var aim = pickAim(selected, tick);
        if (aim == null) return null;
        var center = selected.center(aim, tick);
        boolean interrupt = winner.isInterruptPause();
        if (lastLoggedId != selected.id) {
            log.debug("idle_gaze event=suggest generation={} id={} tick={} available_tick={} source={} sample_tick={} "
                            + "point={} sector={} interrupt={}", generation, selected.id, tick, selected.availableTick,
                    aim.getSource(), aim.getSampleTick(), center != null, aim.getSector(), interrupt);
            lastLoggedId = selected.id;
        }
        var suggestion = new IdleGazeSuggestionResult(generation, selected.id, selected.availableTick,
                center == null ? aim.getExpiresTick() : Math.min(center.getExpiresTick(), aim.getExpiresTick()),
                center == null ? WORLD_SECTOR : POINT, center == null ? null : center.getPoint(),
                center == null ? aim.getSector() : null, interrupt, interrupt ? 18 : 10,
                interrupt || center != null ? REST_HEADING : NEAR_REST_HEADING);
        emitWake(tick, winner, selected, aim, suggestion);
        return suggestion;
    }

    private void emitWake(long tick, GazeOffer winner, GazeCandidate selected, GazeEvidence aim,
            IdleGazeSuggestionResult suggestion) {
        if (wakeController == null || winner.isSustained()) return;
        String wakeKey = wakeKey(selected, aim, tick);
        if (wakeKey.equals(lastWakeKey)) return;
        lastWakeKey = wakeKey;
        Long expiresTick = suggestion.getExpiresTick();
        wakeController.gazeOnset(tick, dimension, selected.key != null ? selected.key : selected.type,
                "gaze:" + generation + ":" + selected.id + ":" + aim.getSource().name(),
                aim.getSource() == IdleGazeSource.SOUND ? "sound_onset" : "visual_onset",
                expiresTick == null ? 0L : expiresTick, wakeEvidence(aim));
    }

    private String wakeKey(GazeCandidate selected, GazeEvidence aim, long tick) {
        String identity = selected.getIdentity();
        if (identity == null) identity = "candidate:" + selected.id;
        return identity + "|" + aim.getSource().name() + "|" + habituation.epoch(aim, tick);
    }

    private static String wakeEvidence(GazeEvidence aim) {
        String evidence = "source=" + aim.getSource().name()
                + ";sector=" + (aim.getSector() == null ? null : aim.getSector().name())
                + ";range=" + (aim.getRange() == null ? null : aim.getRange().name())
                + ";strength=" + (aim.getStrength() == null ? null : aim.getStrength().name())
                + ";sample_tick=" + aim.getSampleTick();
        return evidence.length() <= WAKE_EVIDENCE_LIMIT
                ? evidence : evidence.substring(0, WAKE_EVIDENCE_LIMIT);
    }

    private GazeEvidence pickAim(GazeCandidate candidate, long tick) {
        if (OnsetGaze.sound(candidate, tick, habituation) != null) {
            return candidate.getSamples()[IdleGazeSource.SOUND.ordinal()];
        }
        if (OnsetGaze.visual(candidate, tick, habituation) != null) {
            GazeEvidence best = null;
            long latest = -1;
            for (var sample : candidate.getSamples()) {
                if (sample == null || !sample.live(tick) || sample.getSource() == IdleGazeSource.SOUND) continue;
                if (sample.getSampleTick() < candidate.getVisualOnsetTick()) continue;
                if (sample.getSampleTick() >= latest) {
                    latest = sample.getSampleTick();
                    best = sample;
                }
            }
            return best != null ? best : SustainedGaze.aim(candidate, tick);
        }
        return SustainedGaze.aim(candidate, tick);
    }

    private boolean sameBackground(GazeCandidate candidate, long tick) {
        var aim = SustainedGaze.aim(candidate, tick);
        if (aim == null || candidate.type == null || SustainedGaze.urgent(candidate, tick) || aim.isPlayer()
                || aim.isHostile()) return false;
        for (var prior : candidates) {
            if (prior != candidate && prior.acceptedAim != null
                    && tick - prior.acceptedAt < GROUP_HABITUATION_TICKS && candidate.type.equals(prior.type)
                    && candidate.compatibleRange(prior.acceptedAim)
                    && GazeEvidence.adjacent(aim.getSector(), prior.acceptedAim.getSector())) return true;
        }
        return false;
    }
}
