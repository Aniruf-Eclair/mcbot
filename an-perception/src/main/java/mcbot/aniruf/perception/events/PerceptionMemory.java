package mcbot.aniruf.perception.events;

import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;
import static mcbot.aniruf.perception.events.constant.EventLimits.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToLongFunction;
import mcbot.aniruf.perception.events.domain.PassiveSoundResult;
import mcbot.aniruf.perception.events.domain.PassiveSoundResult.Observation;
import mcbot.aniruf.perception.events.domain.RecentEventsResult;
import mcbot.aniruf.perception.events.domain.RecentEventsResult.*;
import mcbot.aniruf.perception.events.enums.EvidenceCoverage;
import mcbot.aniruf.perception.events.enums.EvidenceRange;
import mcbot.aniruf.perception.events.enums.WorldSector;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.aniruf.query.QueryFrame;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.server.perception.PerceptionEvents;
import mcbot.platform.api.server.perception.domain.PerceptionFact;
import mcbot.platform.api.server.perception.domain.PerceptionFact.Pose;

/** Server-thread only. State belongs to one binding (including its generation, not just UUID).
 * Reads do not consume history; MCP, Lua and internal callers see the same detached evidence. */
public final class PerceptionMemory implements PerceptionEvents.Listener, AutoCloseable {
    private static final RelativeDirection[] SECTORS = RelativeDirection.values();
    private final PerceptionEvents.Subscription subscription;
    @InfoParam(EVIDENCE) private final ArrayDeque<Sound> sounds = new ArrayDeque<>();
    @InfoParam(EVIDENCE) private final ArrayDeque<Observation> audible = new ArrayDeque<>();
    @InfoParam(EVIDENCE) private final ArrayDeque<Damage> damage = new ArrayDeque<>();
    @InfoParam(EVIDENCE) private final ArrayDeque<Item> items = new ArrayDeque<>();
    @InfoParam(EVIDENCE) private final ArrayDeque<Block> blocks = new ArrayDeque<>();
    @InfoParam(EVIDENCE) private final ArrayDeque<Opening> openings = new ArrayDeque<>();
    @InfoParam(SUBJECT) private AnirufRef binding;
    @InfoParam(SOURCE) private EntityRef lastEmitter;
    private long lastTick = -1;
    private long limitedUntil = -1;
    @InfoParam(SAMPLE_TICK) private long lastSoundSnapshotTick = -1;
    @InfoParam(DEADLINE) private long soundLimitedUntil = -1;
    @InfoParam(IDENTITY) private long soundVersion, nextSoundObservationId;
    private boolean closed;

    public PerceptionMemory(PerceptionEvents source) {
        subscription = source.subscribe(this);
    }

    @InfoMethod({VISION, ASSESSMENT})
    @Override
    public boolean watches(@InfoParam(SUBJECT) Pose pose, @InfoParam(POSITION) VecCoords point) {
        if (closed) return false;
        var eye = pose.getEye();
        double dx = point.x() - eye.x(), dy = point.y() - eye.y(), dz = point.z() - eye.z();
        double h = Math.hypot(dx, dz);
        double bearing = Math.toDegrees(Math.atan2(-dx, dz));
        return Math.hypot(h, dy) <= WITNESS_RADIUS
                && (h == 0 || Math.abs(Math.IEEEremainder(bearing - pose.getYaw(), 360)) <= WITNESS_HALF_YAW)
                && Math.abs(Math.toDegrees(Math.atan2(-dy, h)) - pose.getPitch()) <= WITNESS_HALF_PITCH;
    }

    @InfoMethod({SOUND, EVENT})
    @Override
    public void sound(@InfoParam(EVIDENCE) PerceptionFact.Sound fact) {
        var pose = fact.getPose();
        var emitter = fact.getEmitter();
        if (emitter != null && (pose.getBinding().entity().equals(emitter)
                || !pose.getBinding().dimensionKey().equals(emitter.dimensionKey()))) return;
        var point = fact.getPosition();
        var eye = pose.getEye();
        double d = Math.hypot(Math.hypot(point.x() - eye.x(), point.z() - eye.z()), point.y() - eye.y());
        if (!Double.isFinite(d) || !Double.isFinite(fact.getRange()) || fact.getRange() <= 0
                || d > Math.min(HEARING_RADIUS, fact.getRange()) || !accept(pose)) return;
        var sector = direction(pose, point);
        long tick = pose.getTick();
        int count = 1;
        long first = tick;
        var prior = sounds.peekFirst();
        boolean sameStepEmitter = fact.isStep() && emitter != null && emitter.equals(lastEmitter);
        if (sameStepEmitter && prior != null && prior.getDirection() == sector
                && continuesStep(tick, prior.getTick(), prior.getFirstTick())) {
            sounds.removeFirst();
            first = prior.getFirstTick();
            count += prior.getCount();
        }
        var recent = new Sound(fact.getKey(), sector, (int) Math.round(d), count, first, tick, 0L);
        add(sounds, recent, Sound::getTick, SOUND_TICKS);
        rememberAudible(fact, EvidenceRange.at(d), sameStepEmitter);
        lastEmitter = fact.isStep() ? emitter : null;
    }

    @InfoMethod({SOUND, MEMORY})
    private void rememberAudible(@InfoParam(EVIDENCE) PerceptionFact.Sound fact, @InfoParam(RANGE) EvidenceRange range,
            @InfoParam(SOURCE) boolean sameStepEmitter) {
        var pose = fact.getPose();
        long tick = pose.getTick();
        var bearing = WorldSector.between(pose.getEye(), fact.getPosition());
        var prior = audible.peekFirst();
        boolean continues = sameStepEmitter && prior != null && prior.getSector() == bearing
                && continuesStep(tick, prior.getSampleTick(), prior.getFirstTick());
        if (continues) audible.removeFirst();
        if (audible.size() == HISTORY_CAPACITY) {
            soundLimitedUntil = Math.max(soundLimitedUntil, audible.removeLast().getSampleTick() + PASSIVE_SOUND_TICKS);
        }
        audible.addFirst(new Observation(continues ? prior.getObservationId() : ++nextSoundObservationId,
                ++soundVersion, tick, continues ? prior.getFirstTick() : tick, pose.getEye(), pose.getYaw(),
                pose.getPitch(), EvidenceAssociation.key(pose.getBinding(), fact.getEmitter()), bearing, range,
                fact.getKey(), SoundClassification.kind(fact), continues ? prior.getRepeats() + 1 : 1));
    }

    @InfoMethod({SOUND, ASSESSMENT})
    private static boolean continuesStep(@InfoParam(SAMPLE_TICK) long tick, @InfoParam(PREVIOUS) long last,
            @InfoParam(ORIGIN) long first) {
        return tick >= last && tick - last <= STEP_INTERVAL && tick - first < SOUND_TICKS;
    }

    @InfoMethod({VITAL, EVENT})
    @Override
    public void damage(@InfoParam(EVIDENCE) PerceptionFact.Damage fact) {
        if (!Float.isFinite(fact.getAmount()) || fact.getAmount() <= 0 || !accept(fact.getPose())) return;
        add(damage, new Damage(fact.getCause(), fact.getAmount(), fact.getPose().getTick()), Damage::getTick, EVENT_TICKS);
    }

    @InfoMethod({ITEM, EVENT})
    @Override
    public void item(@InfoParam(EVIDENCE) PerceptionFact.Item fact) {
        if (fact.getCount() <= 0 || !accept(fact.getPose())) return;
        add(items, new Item(fact.getType(), fact.getCount(), direction(fact.getPose(), fact.getPosition()),
                fact.isPickup(), fact.isSelf(), fact.getPose().getTick()), Item::getTick, EVENT_TICKS);
    }

    @InfoMethod({BLOCK, EVENT})
    @Override
    public void block(@InfoParam(EVIDENCE) PerceptionFact.BlockChange fact) {
        if (!accept(fact.getPose())) return;
        add(blocks, new Block(fact.getPosition(), fact.getType(), fact.isPlaced(), fact.isSelf(),
                fact.getPose().getTick()), Block::getTick, TERRAIN_TICKS);
        var opening = LocalChanges.opening(fact);
        if (opening != null) add(openings, opening, Opening::getTick, TERRAIN_TICKS);
    }

    @InfoMethod({ENVIRONMENT, EVENT})
    @Override
    public void limited(@InfoParam(SUBJECT) Pose pose) {
        if (accept(pose)) {
            limitedUntil = Math.max(limitedUntil, pose.getTick() + EVENT_TICKS);
            long until = pose.getTick() + PASSIVE_SOUND_TICKS;
            if (until > soundLimitedUntil) {
                soundLimitedUntil = until;
                soundVersion++;
            }
        }
    }

    @InfoMethod({ENVIRONMENT, MEMORY})
    public RecentEventsResult read(@InfoParam(EVIDENCE) QueryFrame frame) {
        return frame.read(RecentEventsResult.class, this, () -> read(frame.self(), frame.tick()));
    }

    @InfoMethod({ENVIRONMENT, MEMORY})
    public RecentEventsResult read(@InfoParam(SUBJECT) AnirufRef self, @InfoParam(SAMPLE_TICK) long tick) {
        if (binding != self || tick < lastTick || closed) reset();
        lastTick = tick;
        binding = closed ? null : self;
        expire(sounds, Sound::getTick, tick - SOUND_TICKS);
        if (sounds.isEmpty()) lastEmitter = null;
        expire(items, Item::getTick, tick - EVENT_TICKS);
        expire(damage, Damage::getTick, tick - EVENT_TICKS);
        expire(blocks, Block::getTick, tick - TERRAIN_TICKS);
        expire(openings, Opening::getTick, tick - TERRAIN_TICKS);
        var audible = new ArrayList<Sound>();
        for (var sound : sounds) {
            if (audible.size() == ROW_LIMIT) break;
            audible.add(new Sound(sound.getKind(), sound.getDirection(), sound.getDistance(),
                    sound.getCount(), sound.getFirstTick(), sound.getTick(), tick - sound.getTick()));
        }
        var structures = LocalChanges.structures(blocks);
        boolean partial = tick < limitedUntil || sounds.size() > ROW_LIMIT || items.size() > ROW_LIMIT
                || damage.size() > ROW_LIMIT || blocks.size() > ROW_LIMIT || openings.size() > ROW_LIMIT
                || structures.size() > ROW_LIMIT;
        return new RecentEventsResult(tick, List.copyOf(audible), first(damage), first(items), first(blocks),
                first(openings), first(structures), partial);
    }

    /** A read-only view of retained sound rows. New publications retain their event IDs across reads. */
    @InfoMethod({SOUND, MEMORY})
    public PassiveSoundResult soundSnapshot(@InfoParam(SUBJECT) AnirufRef self, @InfoParam(SAMPLE_TICK) long tick) {
        return soundSnapshot(self, tick, null);
    }

    /** Returns null for an unchanged publication; version-aware consumers expire rows by sample tick. */
    @InfoMethod({SOUND, MEMORY})
    public PassiveSoundResult soundSnapshot(@InfoParam(SUBJECT) AnirufRef self, @InfoParam(SAMPLE_TICK) long tick,
            @InfoParam(IDENTITY) Long previousVersion) {
        if (binding != self || tick < lastSoundSnapshotTick) reset();
        if (closed || self == null) {
            return new PassiveSoundResult(null, null, tick, soundVersion, EvidenceCoverage.SKIPPED, false, List.of());
        }
        binding = self;
        lastSoundSnapshotTick = tick;
        if (previousVersion != null && previousVersion == soundVersion) return null;
        var observations = new ArrayList<Observation>();
        boolean truncated = tick < soundLimitedUntil;
        for (var entry : audible) {
            long sampled = entry.getSampleTick();
            if (sampled > tick || tick - sampled >= PASSIVE_SOUND_TICKS) continue;
            if (observations.size() == PASSIVE_SOUND_LIMIT) {
                truncated = true;
                break;
            }
            observations.add(entry);
        }
        var coverage = truncated ? EvidenceCoverage.PARTIAL : EvidenceCoverage.COMPLETE;
        return new PassiveSoundResult(self, self.dimensionKey(), tick, soundVersion, coverage, truncated,
                List.copyOf(observations));
    }

    @InfoMethod({ENVIRONMENT, MEMORY})
    private boolean accept(@InfoParam(SUBJECT) Pose pose) {
        if (closed) return false;
        if (binding != pose.getBinding()) reset();
        binding = pose.getBinding();
        lastTick = Math.max(lastTick, pose.getTick());
        return true;
    }

    @InfoMethod({ENVIRONMENT, OBSERVATION})
    private static RelativeDirection direction(@InfoParam(SUBJECT) Pose pose, @InfoParam(POSITION) VecCoords point) {
        var eye = pose.getEye();
        double dx = point.x() - eye.x(), dz = point.z() - eye.z();
        if (dx == 0 && dz == 0) {
            if (point.y() == eye.y()) return RelativeDirection.HERE;
            return point.y() > eye.y() ? RelativeDirection.ABOVE : RelativeDirection.BELOW;
        }
        double yaw = Math.toDegrees(Math.atan2(-dx, dz)) - pose.getYaw() % 360;
        return SECTORS[Math.floorMod((int) Math.round(yaw / 45.), 8)];
    }

    @InfoMethod({ENVIRONMENT, MEMORY})
    private <T> void add(@InfoParam(EVIDENCE) ArrayDeque<T> queue, @InfoParam(EVIDENCE) T entry,
            ToLongFunction<T> time, @InfoParam(DURATION) int ttl) {
        if (queue.size() >= HISTORY_CAPACITY) limitedUntil = Math.max(limitedUntil, time.applyAsLong(queue.removeLast()) + ttl);
        queue.addFirst(entry);
    }

    @InfoMethod({ENVIRONMENT, MEMORY})
    private static <T> void expire(@InfoParam(EVIDENCE) ArrayDeque<T> queue, ToLongFunction<T> time,
            @InfoParam(DEADLINE) long through) {
        while (!queue.isEmpty() && time.applyAsLong(queue.peekLast()) <= through) queue.removeLast();
    }

    @InfoMethod({ENVIRONMENT, MEMORY})
    private static <T> List<T> first(@InfoParam(EVIDENCE) Iterable<T> queue) {
        var result = new ArrayList<T>();
        for (var entry : queue) {
            if (result.size() == ROW_LIMIT) break;
            result.add(entry);
        }
        return List.copyOf(result);
    }

    private void reset() {
        sounds.clear();
        audible.clear();
        items.clear();
        damage.clear();
        blocks.clear();
        openings.clear();
        lastEmitter = null;
        binding = null;
        lastTick = limitedUntil = lastSoundSnapshotTick = soundLimitedUntil = -1;
        soundVersion++;
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            subscription.close();
            reset();
        }
    }
}
