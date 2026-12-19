package mcbot.aniruf.perception.environment;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.perception.block.BlockQuery;
import mcbot.aniruf.perception.common.ObservationLimits;
import mcbot.aniruf.perception.environment.domain.LandscapeParam;
import mcbot.aniruf.perception.environment.domain.LandscapeResult;
import mcbot.aniruf.perception.environment.domain.LandscapeSnapshot;
import mcbot.aniruf.perception.environment.domain.LandscapeSnapshot.Ray;
import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.world.environment.WorldEnvironmentRead;
import mcbot.platform.api.world.environment.domain.ClimateResult;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** Optional short survey. All rays start at the eye, including those used to estimate openings. */
@RequiredArgsConstructor
public final class LandscapeQuery implements AnirufQuery<LandscapeParam, LandscapeResult> {
    static final int STEP = 15;
    private static final int[] OFFSETS = {0, -STEP, STEP, -30, 30, -45, 45, -60, 60};
    private static final int[] ELEVATIONS = {0, -20, 20, -45};
    private static final int GRID_SIZE = OFFSETS.length * ELEVATIONS.length;
    private static final int MAX_AGE = 6;
    public static final int MAX_RANGE = 16;
    private final PostureQuery posture;
    private final BlockQuery blocks;
    private final WorldRaycastRead rays;
    private final WorldEnvironmentRead environment;

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.WEATHER, MethodTag.OBSERVATION})
    public ClimateResult readClimate(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        var at = new BlockRef(frame.self().dimensionKey(), posture.snapshot(frame).placement().block());
        var value = frame.read(ClimateResult.class, List.of(environment, at), 1, () -> environment.climate(at));
        return new ClimateResult(value.getStatus(), value.getBiome(), value.getBaseTemperature(), value.getSkyExposed(),
                value.getEffectiveLight(), value.getRaining(), value.getThundering(), value.getPrecipitation());
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    public Scan start(@InfoParam(ParamTag.RANGE) double radius) {
        ObservationLimits.range(radius);
        return new Scan(Math.min(MAX_RANGE, radius));
    }

    @Override
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    public QuerySampler<LandscapeResult> prepare(@InfoParam(ParamTag.GOAL) LandscapeParam param) {
        if (param == null || param.getRadius() == null) throw new PerceptionException("Missing landscape radius");
        var scan = start(param.getRadius());
        return frame -> {
            long until = frame.read(Long.class, LandscapeQuery.class, () -> System.nanoTime() + 1_000_000L);
            return scan.sample(frame, () -> System.nanoTime() - until < 0)
                    ? QueryStep.compute(scan.snapshot(), LandscapeQuery::analyze) : QueryStep.defer();
        };
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STRUCTURE, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static LandscapeResult analyze(@InfoParam(ParamTag.EVIDENCE) LandscapeSnapshot snapshot) {
        return LandscapeAnalysis.describe(snapshot);
    }

    @RequiredArgsConstructor(access = lombok.AccessLevel.PRIVATE)
    public final class Scan {
        @InfoParam(ParamTag.RANGE)
        private final double range;
        @InfoParam(ParamTag.SUBJECT)
        private AnirufRef self;
        @InfoParam(ParamTag.ORIENTATION)
        private EntityView view;
        @InfoParam(ParamTag.EVIDENCE)
        private ClimateResult climate;
        @InfoParam(ParamTag.POSITION)
        private double feetY;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private long firstTick, endTick;
        @InfoParam(ParamTag.PROGRESS)
        private int index, unknown, rayCount;
        @InfoParam(ParamTag.EVIDENCE)
        private final List<Ray> samples = new ArrayList<>();
        @InfoParam(ParamTag.TRUNCATED)
        private boolean interrupted;

        /** Advance from a survey cursor with its existing deadline. Completion may be partial. */
        @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
        public boolean sample(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, BooleanSupplier hasTime) {
            var observer = posture.snapshot(frame);
            var live = observer.view().orElse(null);
            if (self == null) {
                climate = readClimate(frame);
                firstTick = frame.tick();
                self = frame.self();
                feetY = observer.placement().position().y();
                view = live;
                rayCount = GRID_SIZE;
                if (live != null) {
                    // Append the exact center ray unless the fixed grid already includes it.
                    rayCount++;
                    for (int angle : ELEVATIONS) if (angle == -live.pitch()) rayCount--;
                }
            }
            endTick = frame.tick();
            if (self != frame.self()) throw new PerceptionException("Landscape observer changed");
            if (interrupted || climate.getStatus() != TerrainStatus.LOADED
                    || endTick < firstTick || endTick - firstTick >= MAX_AGE || !aligned(live)) {
                interrupted = true;
                samples.clear();
                return true;
            }
            while (index < rayCount) {
                if (frame.remaining() == 0 || !hasTime.getAsBoolean()) return false;
                boolean center = index == GRID_SIZE;
                int azimuth = center ? 0 : OFFSETS[index / ELEVATIONS.length];
                // Keep level and floor samples when in view; a steep look never sees behind the camera.
                double elevation = center ? -view.pitch() : ELEVATIONS[index % ELEVATIONS.length];
                if (Math.abs(elevation + view.pitch()) <= 45) {
                    var ray = cast(frame, azimuth, elevation);
                    if (ray == null) unknown++;
                    else samples.add(ray);
                }
                index++;
            }
            return true;
        }

        @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
        private boolean aligned(@InfoParam(ParamTag.EVIDENCE) EntityView current) {
            if (current == null || view == null || Math.abs(current.pitch()) > 90) return false;
            var a = current.eyePosition();
            var b = view.eyePosition();
            return Math.abs(Math.IEEEremainder(current.yaw() - view.yaw(), 360)) <= 4
                    && Math.abs(current.pitch() - view.pitch()) <= 4
                    && Math.abs(a.x() - b.x()) <= .25 && Math.abs(a.y() - b.y()) <= .25
                    && Math.abs(a.z() - b.z()) <= .25;
        }

        @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
        public LandscapeSnapshot snapshot() {
            if (self == null) throw new PerceptionException("Landscape not sampled");
            return new LandscapeSnapshot(firstTick, endTick, climate, feetY, List.copyOf(samples), unknown,
                    interrupted || index < rayCount || unknown > 0);
        }

        @InfoMethod({MethodTag.VISION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
        private Ray cast(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, @InfoParam(ParamTag.DIRECTION) int azimuth,
                @InfoParam(ParamTag.ORIENTATION) double elevation) {
            // Reuse the same keys as the surrounding panorama where sight lines coincide.
            double yaw = Math.toRadians(view.yaw() + Math.floorMod(azimuth, 360));
            double angle = Math.toRadians(elevation);
            var vector = new VecCoords(-Math.sin(yaw) * Math.cos(angle), Math.sin(angle),
                    Math.cos(yaw) * Math.cos(angle));
            var request = new RaycastParam(self.dimensionKey(), view.eyePosition(), null, vector, range,
                    true, false, false, self.entity());
            var hit = frame.read(RaycastResult.class, List.of(rays, request), 1, () -> rays.cast(request));
            if (hit.kind() == RaycastHitKind.MISS) return new Ray(azimuth, elevation, range, null, null, null, null);
            var ref = hit.block().orElse(null);
            if (hit.kind() != RaycastHitKind.BLOCK || ref == null || !self.dimensionKey().equals(ref.dimensionKey())
                    || !(hit.distance() > 0 && hit.distance() <= range)) return null;
            var block = blocks.inspect(frame, ref);
            if (block.getStatus() != TerrainStatus.LOADED || !Boolean.FALSE.equals(block.getAir())
                    || !ref.equals(block.getRef()) || block.getTypeKey() == null) return null;
            String piece = null;
            if (LandscapeAnalysis.constructed(block)) {
                piece = frame.read(String.class, List.of(environment, ref), 1,
                        () -> environment.coveringPiece(ref).orElse(null));
            }
            return new Ray(azimuth, elevation, hit.distance(), hit.hitPos(), hit.face().orElse(null), block, piece);
        }
    }
}
