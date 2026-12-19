package mcbot.aniruf.chunk;

import static mcbot.aniruf.chunk.constant.ViewChunkLimits.*;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.chunk.domain.ChunkView;
import mcbot.aniruf.chunk.enums.ChunkNeed;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.chunk.WorldChunkAccess;
import mcbot.platform.api.world.chunk.domain.ChunkRef;

/** Per-session temporary terrain. All methods run on the server thread. */
@RequiredArgsConstructor
public final class AnirufViewChunks implements AutoCloseable {
    private final WorldChunkAccess chunks;
    private final ChunkDemand demand;
    @InfoParam(ParamTag.SUBJECT)
    private final Map<ChunkRef, Lease> held = new LinkedHashMap<>();
    @InfoParam({ParamTag.AREA, ParamTag.REFERENCE})
    private final Map<ChunkRef, Long> retryAfter = new HashMap<>();
    @InfoParam(ParamTag.TARGET)
    private ChunkView anchor;
    @InfoParam({ParamTag.AREA, ParamTag.REFERENCE})
    private List<ChunkRef> wanted = List.of();
    private int cursor;
    private long nextSample;
    @InfoParam(ParamTag.TIMESTAMP)
    private long lastTick = Long.MIN_VALUE;
    private boolean closed;

    /** A null view means the body is no longer available. Each rebind must publish a fresh handle. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    public void tick(@InfoParam(ParamTag.TIMESTAMP) long tick, @InfoParam(ParamTag.EVIDENCE) ChunkView view) {
        if (closed) return;
        if (view == null || view.getViewDistance() <= RESIDENT_RADIUS) {
            clear();
            return;
        }
        if (anchor != null && anchor.getBinding() != view.getBinding()) clear();
        if (lastTick == tick) return;
        lastTick = tick;

        if (anchor == null || turned(view)) {
            anchor = view;
            nextSample = tick + STABLE_TICKS;
            replaceDemand(tick, List.of());
        } else if (moved(view)) {
            // Discard any unissued requests from the previous position immediately.
            anchor = view;
            replaceDemand(tick, List.of());
        }
        if (tick >= nextSample) {
            nextSample = tick + SAMPLE_TICKS;
            retryAfter.values().removeIf(deadline -> tick >= deadline);
            replaceDemand(tick, demand.sample(view, ref -> {
                if (!eligible(view, ref)) return ChunkNeed.IGNORE;
                if (held.containsKey(ref)) return ChunkNeed.RETAIN;
                return chunks.isLoaded(ref) ? ChunkNeed.IGNORE : ChunkNeed.REQUEST;
            }));
        }
        expire(tick, view);
        acquire(view, tick);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private boolean turned(@InfoParam(ParamTag.EVIDENCE) ChunkView view) {
        return Math.abs(Math.IEEEremainder(view.getYaw() - anchor.getYaw(), 360)) > ANGLE_TOLERANCE
                || Math.abs(view.getPitch() - anchor.getPitch()) > ANGLE_TOLERANCE;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private boolean moved(@InfoParam(ParamTag.EVIDENCE) ChunkView view) {
        return !anchor.getViewDistance().equals(view.getViewDistance())
                || chunk(anchor.getEye().x()) != chunk(view.getEye().x())
                || chunk(anchor.getEye().z()) != chunk(view.getEye().z());
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private static int chunk(double coordinate) {
        return (int) Math.floor(coordinate) >> 4;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private static int radius(@InfoParam(ParamTag.EVIDENCE) ChunkView view,
            @InfoParam(ParamTag.REFERENCE) ChunkRef ref) {
        return Math.max(Math.abs(ref.getX() - chunk(view.getEye().x())),
                Math.abs(ref.getZ() - chunk(view.getEye().z())));
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private boolean eligible(@InfoParam(ParamTag.EVIDENCE) ChunkView view,
            @InfoParam(ParamTag.REFERENCE) ChunkRef ref) {
        int distance = radius(view, ref);
        return distance > RESIDENT_RADIUS && distance <= view.getViewDistance()
                && view.getBinding().dimensionKey().equals(ref.getDimensionKey()) && !retryAfter.containsKey(ref);
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private void replaceDemand(@InfoParam(ParamTag.TIMESTAMP) long tick,
            @InfoParam({ParamTag.AREA, ParamTag.REFERENCE}) List<ChunkRef> ordered) {
        wanted = ordered;
        cursor = 0;
        for (Lease lease : held.values()) {
            if (lease.idleSince == Long.MAX_VALUE) lease.idleSince = tick;
        }
        for (ChunkRef ref : wanted) {
            Lease lease = held.get(ref);
            if (lease != null) lease.idleSince = Long.MAX_VALUE;
        }
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private void expire(@InfoParam(ParamTag.TIMESTAMP) long tick, @InfoParam(ParamTag.EVIDENCE) ChunkView view) {
        var entries = held.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            ChunkRef ref = entry.getKey();
            Lease lease = entry.getValue();
            if (!eligible(view, ref) || tick - lease.idleSince >= RELEASE_DELAY) {
                chunks.release(ref);
                entries.remove();
            } else if (tick >= lease.checkReadyAt) {
                if (chunks.isLoaded(ref)) {
                    lease.checkReadyAt = Long.MAX_VALUE;
                } else {
                    chunks.release(ref);
                    entries.remove();
                    retryAfter.put(ref, tick + LOAD_TIMEOUT);
                }
            }
        }
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private void acquire(@InfoParam(ParamTag.EVIDENCE) ChunkView view, @InfoParam(ParamTag.TIMESTAMP) long tick) {
        int remaining = STARTS_PER_TICK;
        while (remaining > 0 && cursor < wanted.size()) {
            ChunkRef ref = wanted.get(cursor++);
            // A newly ready chunk might be ours. Membership, not readiness, determines ownership.
            if (held.containsKey(ref) || !eligible(view, ref) || chunks.isLoaded(ref)) continue;
            if (held.size() == MAX_HELD && !evictOldestIdle()) return;
            remaining--;
            if (chunks.request(ref)) held.put(ref, new Lease(tick));
        }
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    private boolean evictOldestIdle() {
        ChunkRef oldest = null;
        long since = Long.MAX_VALUE;
        for (var entry : held.entrySet()) {
            if (entry.getValue().idleSince < since) {
                oldest = entry.getKey();
                since = entry.getValue().idleSince;
            }
        }
        if (oldest == null) return false;
        chunks.release(oldest);
        held.remove(oldest);
        return true;
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    public void clear() {
        held.keySet().forEach(chunks::release);
        held.clear();
        retryAfter.clear();
        anchor = null;
        wanted = List.of();
        lastTick = Long.MIN_VALUE;
    }

    @Override
    public void close() {
        clear();
        closed = true;
    }

    private static final class Lease {
        long checkReadyAt;
        long idleSince = Long.MAX_VALUE;

        Lease(@InfoParam(ParamTag.TIMESTAMP) long tick) {
            checkReadyAt = tick + LOAD_TIMEOUT;
        }
    }
}
