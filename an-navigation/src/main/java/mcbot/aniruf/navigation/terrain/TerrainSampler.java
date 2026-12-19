package mcbot.aniruf.navigation.terrain;

import static mcbot.aniruf.navigation.constant.NavigationLimits.*;

import java.util.AbstractList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QueryPrefetch;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.exception.NavigationException;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import mcbot.aniruf.navigation.terrain.domain.Sampling;
import mcbot.aniruf.navigation.terrain.domain.TerrainColumn;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.terrain.TerrainRevision;
import mcbot.platform.api.world.terrain.WorldTerrainRead;
import mcbot.platform.api.world.terrain.constant.TerrainLimits;
import mcbot.platform.api.world.terrain.domain.TerrainQueryParam;
import mcbot.platform.api.world.terrain.domain.WorldBounds;

/** Samples a column atomically. Only the detached snapshot crosses to the query worker. */
public final class TerrainSampler implements QueryPrefetch {
    private final PostureQuery posture;
    private final TerrainCache cache;
    private TerrainSweep sweep;

    public TerrainSampler(PostureQuery posture, WorldTerrainRead terrain, WorldCollisionRead collisions) {
        this.posture = posture;
        this.cache = new TerrainCache(terrain, collisions);
    }

    @Override public void reset() {
        sweep = null;
        cache.clear();
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    @Override public void prefetch(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        var self = posture.snapshot(frame);
        if (!self.alive() || !self.ref().equals(frame.self().entity())) return;
        var body = posture.geometry(frame).getBounds();
        var world = cache.bind(frame);
        if (world == null) return;
        int direction = TerrainSweep.direction(self);
        var location = self.placement().block();
        int top = top(body, PREFETCH_VERTICAL_RADIUS);
        if (sweep == null || !sweep.matches(location, top, direction, world)) {
            frame.checkTime();
            sweep = new TerrainSweep(location, top, direction, world, body);
        }
        sweep.advance(frame, cache);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private static int top(@InfoParam(ParamTag.SUBJECT) Box3d body, @InfoParam(ParamTag.RANGE) int vertical) {
        return (int) Math.ceil(body.maxY() + vertical + JUMP_APEX);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    public <R extends AnirufResult> QuerySampler<R> prepare(@InfoParam(ParamTag.AREA) NavigationBounds bounds,
            Function<TerrainSnapshot, R> calculate) {
        return prepare(bounds, calculate, null, null);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    public <R extends AnirufResult> QuerySampler<R> prepare(
            @InfoParam(ParamTag.AREA) NavigationBounds bounds, TerrainProbe<R> probe) {
        return prepare(bounds, probe::calculate, probe, null);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    public <R extends AnirufResult> QuerySampler<R> prepare(@InfoParam(ParamTag.AREA) NavigationBounds bounds,
            Function<TerrainSnapshot, R> calculate, Function<Sampling, R> budgetExceeded) {
        return prepare(bounds, calculate, null, budgetExceeded);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    public <R extends AnirufResult> QuerySampler<R> prepare(
            @InfoParam(ParamTag.AREA) NavigationBounds bounds, TerrainProbe<R> probe,
            Function<Sampling, R> budgetExceeded) {
        return prepare(bounds, probe::calculate, probe, budgetExceeded);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private <R extends AnirufResult> QuerySampler<R> prepare(@InfoParam(ParamTag.AREA) NavigationBounds bounds,
            Function<TerrainSnapshot, R> calculate, TerrainProbe<R> probe, Function<Sampling, R> budgetExceeded) {
        if (bounds == null || !within(bounds.getRadius(), 0, MAX_RADIUS)
                || !within(bounds.getVerticalRadius(), 0, MAX_VERTICAL_RADIUS)
                || !within(bounds.getMaxDrop(), 0, MAX_DROP)
                || !within(bounds.getMaxExpanded(), 1, MAX_EXPANDED)) {
            throw new NavigationException("Invalid navigation range, drop or expansion budget");
        }
        return new Cursor<>(bounds, calculate, probe, budgetExceeded);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private static boolean within(Integer value, int low, int high) {
        return value != null && value >= low && value <= high;
    }

    @RequiredArgsConstructor
    private final class Cursor<R extends AnirufResult> implements QuerySampler<R> {
        @InfoParam(ParamTag.AREA)
        private final NavigationBounds bounds;
        private final Function<TerrainSnapshot, R> calculate;
        private final TerrainProbe<R> probe;
        private final Function<Sampling, R> budgetExceeded;
        @InfoParam(ParamTag.AREA)
        private TerrainColumn[] columns;
        @InfoParam(ParamTag.REFERENCE)
        private TerrainRevision[] revisions;
        private boolean tracked;
        @InfoParam(ParamTag.AREA)
        private WorldBounds world;
        private int ahead;
        private ColumnOrder order;
        private int sampled;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private long firstTick = Long.MIN_VALUE;
        @InfoParam(ParamTag.SUBJECT)
        private Box3d body;
        @InfoParam(ParamTag.AREA)
        private Box3d border;
        @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
        private Vec3d start;
        @InfoParam({ParamTag.CONSTRAINT, ParamTag.POSITION})
        private Coords min;
        @InfoParam(ParamTag.DIRECTION)
        private int side;
        @InfoParam(ParamTag.DISTANCE)
        private int height;
        @InfoParam(ParamTag.UNKNOWN)
        private int unknown;

        @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
        private TerrainQueryParam range(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, int index) {
            int x = min.x() + index % side;
            int z = min.z() + index / side;
            return new TerrainQueryParam(frame.self().dimensionKey(), new Coords(x, min.y(), z),
                    new Coords(x, min.y() + height - 1, z));
        }

        @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
        @Override public void prefetch(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            if (columns == null || !sameOrigin(frame)) return;
            // Stop at the next decision point. A successful probe needs no later columns.
            int end = columns.length;
            if (unknown == 0 && sampled < order.localEnd) {
                end = sampled < order.directEnd ? order.directEnd : order.localEnd;
            }
            ahead = Math.max(ahead, sampled);
            int limit = Math.min(ahead + CACHED_COLUMNS_PER_SLICE, end);
            while (ahead < limit) {
                cache.observe(frame, range(frame, order.indices[ahead]), true);
                ahead++;
            }
        }

        @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
        private boolean sameOrigin(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            return Objects.equals(world, cache.bind(frame)) && body.equals(posture.geometry(frame).getBounds());
        }

        @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
        @Override public boolean current(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            // Rewind through the cache, not the world. Only invalid or volatile columns need reads.
            if (tracked) {
                if (!sameOrigin(frame)) return restart();
                for (int i = 0; i < sampled; i++) {
                    if (revisions[i] != null && !revisions[i].current()) return restart();
                }
            }
            return true;
        }

        private boolean restart() {
            start = null;
            columns = null;
            revisions = null;
            tracked = false;
            border = null;
            sampled = ahead = unknown = 0;
            return false;
        }

        @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
        @Override
        public QueryStep<R> sample(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            if (tracked && !sameOrigin(frame)) restart();
            if (start == null) {
                if (!frame.tryAcquire(2)) return QueryStep.defer();
                begin(frame);
                if (columns == null) return QueryStep.ready(budgetExceeded.apply(sampling(frame)));
            }
            int slice = 0;
            while (sampled < columns.length) {
                if (slice == CACHED_COLUMNS_PER_SLICE) return QueryStep.defer();
                int index = order.indices[sampled];
                var observation = cache.observe(frame, range(frame, index), false);
                var column = observation.getColumn();
                revisions[sampled] = observation.getRevision();
                tracked |= observation.getRevision() != null;
                columns[index] = column;
                unknown += column.getUnknown().size();
                sampled++;
                slice++;
                if (probe == null || unknown != 0 || sampled == columns.length) continue;
                if (sampled == order.directEnd) {
                    if (!current(frame)) return QueryStep.defer();
                    var result = probe.direct(snapshot(frame));
                    if (result.isPresent()) return QueryStep.ready(result.get());
                }
                if (sampled == order.localEnd) {
                    if (!current(frame)) return QueryStep.defer();
                    return QueryStep.probe(snapshot(frame), probe::local);
                }
            }
            if (!current(frame)) return QueryStep.defer();
            return QueryStep.compute(snapshot(frame), calculate);
        }

        @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
        private TerrainSnapshot snapshot(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            var data = sampled == columns.length ? List.of(columns)
                    : new PartialColumns(columns.clone(), min, side, height);
            var limit = bounds;
            if (sampled == order.localEnd && sampled < columns.length && bounds.getMaxExpanded() > PROBE_EXPANSIONS) {
                limit = new NavigationBounds(bounds.getRadius(), bounds.getVerticalRadius(),
                        bounds.getMaxDrop(), PROBE_EXPANSIONS, bounds.isRequireWalkEnvelope());
            }
            return new TerrainSnapshot(limit, sampling(frame), body, border, min, side, data);
        }

        @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
        private Sampling sampling(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            return new Sampling(frame.self().dimensionKey(), start, firstTick, frame.tick(),
                    sampled * height, unknown);
        }

        @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
        private void begin(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            // Sampling describes this request, including retries, regardless of cache age.
            if (firstTick == Long.MIN_VALUE) firstTick = frame.tick();
            body = posture.geometry(frame).getBounds();
            double bodyHeight = body.maxY() - body.minY();
            if (body.maxX() - body.minX() > 1 || body.maxZ() - body.minZ() > 1 || bodyHeight > 3) {
                throw new NavigationException("Navigation requires a player-sized body");
            }
            world = cache.bind(frame);
            if (world != null) {
                border = new Box3d(world.getMinX(), world.getMinY(), world.getMinZ(),
                        world.getMaxX(), world.getMaxY(), world.getMaxZ());
            }
            start = new Vec3d((body.minX() + body.maxX()) / 2, body.minY(), (body.minZ() + body.maxZ()) / 2);
            // One halo for protruding shapes, a support row below, and head space at jump apex.
            int radius = bounds.getRadius() + 1;
            int vertical = bounds.getVerticalRadius();
            side = 2 * radius + 1;
            min = new Coords((int) Math.floor(start.x()) - radius, (int) Math.floor(start.y()) - vertical - 2,
                    (int) Math.floor(start.z()) - radius);
            height = top(body, vertical) - min.y() + 1;
            if (height > TerrainLimits.MAX_CELLS || side * side * height > MAX_CELLS || 2 * height > frame.maxRead()) {
                if (budgetExceeded != null) return;
                throw new NavigationException("Navigation sampling volume or column exceeds its budget");
            }
            columns = new TerrainColumn[side * side];
            revisions = new TerrainRevision[columns.length];
            order = new ColumnOrder(min, side, body, start, probe == null ? null : probe.target());
        }
    }

    /** Detached, read-only index. Materialize unknown boxes only for columns the probe visits. */
    @RequiredArgsConstructor
    private static final class PartialColumns extends AbstractList<TerrainColumn> {
        @InfoParam(ParamTag.EVIDENCE)
        private final TerrainColumn[] data;
        @InfoParam({ParamTag.CONSTRAINT, ParamTag.POSITION})
        private final Coords min;
        @InfoParam(ParamTag.DIRECTION)
        private final int side;
        @InfoParam(ParamTag.DISTANCE)
        private final int height;

        @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
        @Override public int size() { return data.length; }

        @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
        @Override public TerrainColumn get(int index) {
            var column = data[index];
            if (column != null) return column;
            int x = min.x() + index % side, z = min.z() + index / side;
            var box = new Box3d(x, min.y(), z, x + 1, min.y() + height, z + 1);
            return data[index] = new TerrainColumn(List.of(), List.of(), List.of(box), 0L);
        }
    }
}
