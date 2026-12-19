package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.survey.SurveyDirectionFilter.*;
import static mcbot.aniruf.perception.survey.constant.SurveyLimits.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import lombok.Getter;
import lombok.Value;
import mcbot.aniruf.perception.block.BlockQuery;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.aniruf.perception.survey.domain.LandmarkSample;
import mcbot.aniruf.perception.survey.domain.LandmarkSample.Hit;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.domain.SurroundingsView;
import mcbot.aniruf.perception.survey.domain.SurroundingsView.SightLines;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.aniruf.query.QueryFrame;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.vision.constant.VisionLimits;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** Request-local snapshots. The two probe stages never hold a frame, reader, or resolver. */
final class SurveyLandmarks {
    private static final int LIGHT_READ_RESERVE = 4;
    private static final InteractBlockFace[] FACES = InteractBlockFace.values();
    private static final RelativeDirection[] DIRECTIONS = RelativeDirection.values();
    private static final int[] ELEVATIONS = {0, 20, -20};
    @InfoParam(ParamTag.DIMENSION)
    private final String dimension;
    @InfoParam(ParamTag.CONSTRAINT)
    private final PerceptionParam param;
    @InfoParam(ParamTag.EVIDENCE)
    @Getter private final SceneObservationFrame view;
    @InfoParam(ParamTag.EVIDENCE)
    @Getter private VisibleResult sight;
    @InfoParam(ParamTag.EVIDENCE)
    private final List<VisionBlockHit> hits = new ArrayList<>();
    @InfoParam(ParamTag.EVIDENCE)
    private final Map<BlockRef, Hit> panoramaHits = new LinkedHashMap<>();
    @InfoParam({ParamTag.REFERENCE, ParamTag.EVIDENCE})
    private final Set<BlockRef> blockEntities = new HashSet<>();
    @InfoParam(ParamTag.DISTANCE)
    private final Double[] distances = new Double[8 * ELEVATIONS.length];
    @InfoParam(ParamTag.PROGRESS)
    private int line;
    @InfoParam(ParamTag.EVIDENCE)
    private List<Hit> targets;
    @InfoParam(ParamTag.PROGRESS)
    private int inspected;
    @InfoParam(ParamTag.EVIDENCE)
    private final List<LandmarkSample> samples = new ArrayList<>();
    @InfoParam(ParamTag.TRUNCATED)
    private boolean truncated;
    @InfoParam(ParamTag.RESULT)
    @Getter private Read read;
    @InfoParam(ParamTag.DURATION)
    @Getter private long workerNanos;

    SurveyLandmarks(@InfoParam(ParamTag.DIMENSION) String dimension, @InfoParam(ParamTag.CONSTRAINT) PerceptionParam param,
            @InfoParam(ParamTag.EVIDENCE) VisibleResult sight) {
        this.dimension = dimension;
        this.param = param;
        this.sight = sight;
        var vision = sight.getObservation();
        view = new SceneObservationFrame(sight.getSampleTick(), vision.eye(), vision.yaw(), vision.pitch());
        hits.addAll(vision.blockHits());
    }

    @Value
    static class Read {
        @InfoParam(ParamTag.EVIDENCE)
        List<LandmarkSample> front;
        @InfoParam(ParamTag.SUMMARY)
        SurroundingsView summary;
        @InfoParam(ParamTag.TRUNCATED)
        boolean truncated;
        @InfoParam({ParamTag.DIAGNOSTIC, ParamTag.QUANTITY})
        int beHits, beSelected, beInspected, beValid, beFront, beSummary;
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    Read legacy(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, BlockQuery blocks, WorldRaycastRead rays,
            SurveyTiming timing) {
        long start = System.nanoTime();
        int before = frame.remaining();
        panorama(frame, rays, () -> true);
        timing.panorama(start, before - frame.remaining(), false);
        select(Math.min(LANDMARK_INSPECTIONS, Math.max(0, frame.remaining() - LIGHT_READ_RESERVE)));
        start = System.nanoTime();
        before = frame.remaining();
        inspect(frame, blocks, () -> true);
        timing.details(start, before - frame.remaining());
        return summarize();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void append(@InfoParam(ParamTag.EVIDENCE) List<VisionBlockHit> page) {
        hits.addAll(page);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    boolean panorama(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, WorldRaycastRead rays,
            BooleanSupplier hasTime) {
        while (line < distances.length) {
            var dir = DIRECTIONS[line / ELEVATIONS.length];
            if (matches(dir, param.getDirection()) && rays != null && Float.isFinite(view.getYaw())) {
                if (frame.remaining() <= LIGHT_READ_RESERVE || !hasTime.getAsBoolean()) return false;
                double bearing = Math.toRadians(view.getYaw() + dir.ordinal() * 45);
                distances[line] = cast(frame, rays, param.getRadius(), dir, bearing, ELEVATIONS[line % ELEVATIONS.length]);
            }
            line++;
        }
        return true;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    Optional<PerceptionResult> mergeAndSelect() {
        long start = System.nanoTime();
        var merged = new LinkedHashMap<BlockRef, VisionBlockHit>();
        for (var hit : hits) merged.merge(hit.getBlock(), hit, this::mergeFaces);
        hits.clear();
        var ordered = merged.values().stream().sorted(Comparator.comparingDouble(VisionBlockHit::getDistance))
                .limit(VisionLimits.MAX_BLOCK_HITS).toList();
        var first = sight.getObservation();
        var observation = new VisionQueryResult(first.eye(), first.yaw(), first.pitch(),
                first.pick(), first.entityHits(), ordered);
        observation.supplement().setContacts(first.supplement().getContacts());
        observation.supplement().setObserverVelocity(first.supplement().getObserverVelocity());
        observation.supplement().setObserverDefense(first.supplement().getObserverDefense());
        observation.supplement().setPartial(first.supplement().isPartial());
        sight = new VisibleResult(sight.getSampleTick(), observation, sight.isEntityLimitReached(),
                ordered.size() >= VisionLimits.MAX_BLOCK_HITS, sight.isEntityRaysTruncated());
        select(LANDMARK_INSPECTIONS);
        workerNanos += System.nanoTime() - start;
        return Optional.empty();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private VisionBlockHit mergeFaces(@InfoParam(ParamTag.EVIDENCE) VisionBlockHit earlier,
            @InfoParam(ParamTag.EVIDENCE) VisionBlockHit later) {
        var faces = new EnumMap<InteractBlockFace, VecCoords>(InteractBlockFace.class);
        faces.putAll(earlier.getFaces());
        later.getFaces().forEach((face, point) -> faces.merge(face, point, (a, b) ->
                distance(view.getOrigin(), a) <= distance(view.getOrigin(), b) ? a : b));
        var capability = later.getHasBlockEntity() == null ? earlier.getHasBlockEntity() : later.getHasBlockEntity();
        return new VisionBlockHit(earlier.getBlock(), Math.min(earlier.getDistance(), later.getDistance()),
                Map.copyOf(faces), capability);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    boolean selected() { return targets != null; }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    boolean inspect(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, BlockQuery blocks, BooleanSupplier hasTime) {
        while (inspected < targets.size()) {
            if (frame.remaining() <= LIGHT_READ_RESERVE || !hasTime.getAsBoolean()) return false;
            var point = targets.get(inspected);
            var block = blocks.inspect(frame, point.getRef());
            inspected++;
            if (block.getStatus() == TerrainStatus.LOADED && Boolean.FALSE.equals(block.getAir())
                    && block.getTypeKey() != null) {
                samples.add(new LandmarkSample(block, point));
            } else {
                truncated = true;
            }
        }
        return true;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    Optional<PerceptionResult> group() {
        long start = System.nanoTime();
        read = summarize();
        workerNanos += System.nanoTime() - start;
        return Optional.empty();
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.ASSESSMENT})
    private Read summarize() {
        var lines = new EnumMap<RelativeDirection, SightLines>(RelativeDirection.class);
        int unknown = 0;
        for (int i = 0; i < distances.length; i += ELEVATIONS.length) {
            var dir = DIRECTIONS[i / ELEVATIONS.length];
            if (!matches(dir, param.getDirection())) continue;
            var level = distances[i];
            var up = distances[i + 1];
            var down = distances[i + 2];
            if (level == null) unknown++;
            if (up == null) unknown++;
            if (down == null) unknown++;
            if (level != null || up != null || down != null) lines.put(dir, new SightLines(level, up, down));
        }
        var groups = LandmarkGroups.group(samples, blockEntities);
        var visible = LandmarkGroups.order(groups, true);
        var front = visible.stream().limit(LANDMARK_LIMIT).map(LandmarkGroups.Group::getFront).toList();
        var around = LandmarkGroups.order(groups, false).stream().limit(SUMMARY_LIMIT).toList();
        var summary = new SurroundingsView(true, false, FRONT_HORIZONTAL_DEGREES, FRONT_VERTICAL_DEGREES,
                unknown, Collections.unmodifiableMap(lines),
                around.stream().map(LandmarkGroups.Group::getLandmark).toList());
        return new Read(front, summary, truncated || visible.size() > LANDMARK_LIMIT || groups.size() > SUMMARY_LIMIT,
                blockEntities.size(), countTargets(targets.size()), countTargets(inspected),
                (int) samples.stream().filter(sample -> blockEntities.contains(sample.getHit().getRef())).count(),
                (int) front.stream().filter(sample -> blockEntities.contains(sample.getHit().getRef())).count(),
                (int) around.stream().filter(LandmarkGroups.Group::isBlockEntity).count());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private int countTargets(@InfoParam(ParamTag.QUANTITY) int count) {
        return (int) targets.stream().limit(count).filter(hit -> blockEntities.contains(hit.getRef())).count();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private Double cast(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, WorldRaycastRead rays,
            @InfoParam(ParamTag.RANGE) double range,
            @InfoParam(ParamTag.DIRECTION) RelativeDirection dir, @InfoParam(ParamTag.ORIENTATION) double bearing,
            @InfoParam(ParamTag.ORIENTATION) int elevation) {
        double angle = Math.toRadians(elevation);
        var vector = new VecCoords(-Math.sin(bearing) * Math.cos(angle), Math.sin(angle),
                Math.cos(bearing) * Math.cos(angle));
        var self = frame.self();
        var request = new RaycastParam(self.dimensionKey(), view.getOrigin(), null, vector, range,
                true, false, false, self.entity());
        var ray = frame.read(RaycastResult.class, List.of(rays, request), 1, () -> rays.cast(request));
        if (ray.kind() == RaycastHitKind.MISS) return range;
        var ref = ray.block().orElse(null);
        if (ray.kind() != RaycastHitKind.BLOCK || ref == null || !self.dimensionKey().equals(ref.dimensionKey())
                || !Double.isFinite(ray.distance()) || ray.distance() < 0 || ray.distance() > range) return null;
        if (Boolean.TRUE.equals(ray.hasBlockEntity())) blockEntities.add(ref);
        panoramaHits.putIfAbsent(ref, new Hit(ref, ray.hitPos(), dir, ray.distance(), false));
        return Math.round(ray.distance() * 10) / 10d;
    }

    /** Reserve a few confirmed front hits, then keep the panorama and rotate through spatial bands. */
    @InfoMethod({MethodTag.VISION, MethodTag.BLOCK, MethodTag.ASSESSMENT})
    private void select(@InfoParam(ParamTag.CONSTRAINT) int limit) {
        var selected = new LinkedHashMap<BlockRef, Hit>();
        var bands = new LinkedHashMap<Integer, ArrayDeque<Hit>>();
        for (var hit : sight.getObservation().blockHits()) {
            var ref = hit.getBlock();
            if (!dimension.equals(ref.dimensionKey())) continue;
            var point = nearestFace(hit, view.getOrigin(), param.getRadius());
            if (point == null) continue;
            var dir = direction(view, point);
            if (!matches(dir, param.getDirection())) continue;
            double d = distance(view.getOrigin(), point);
            var candidate = new Hit(ref, point, dir, d, true);
            if (Boolean.TRUE.equals(hit.getHasBlockEntity())) blockEntities.add(ref);
            if (blockEntities.contains(ref) && selected.size() < BLOCK_ENTITY_INSPECTIONS) {
                selected.put(ref, candidate);
                continue;
            }
            // A panorama hit alone never grants a front reference. Keep the actual front face.
            if (panoramaHits.replace(ref, candidate) != null) continue;
            double dy = point.y() - view.getOrigin().y();
            int height = dy < -0.75 ? 0 : dy > 0.75 ? 2 : 1;
            int range = d <= 4 ? 0 : d <= 12 ? 1 : 2;
            int key = (dir == null ? -1 : dir.ordinal()) * 9 + height * 3 + range;
            bands.computeIfAbsent(key, ignored -> new ArrayDeque<>()).add(candidate);
        }
        panoramaHits.forEach(selected::putIfAbsent);
        while (!bands.isEmpty() && selected.size() < limit) {
            var next = bands.values().iterator();
            while (next.hasNext() && selected.size() < limit) {
                var band = next.next();
                var hit = band.remove();
                selected.putIfAbsent(hit.getRef(), hit);
                if (band.isEmpty()) next.remove();
            }
        }
        truncated = !bands.isEmpty() || selected.size() > limit;
        targets = selected.values().stream().limit(limit).toList();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static VecCoords nearestFace(@InfoParam(ParamTag.EVIDENCE) VisionBlockHit hit,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords origin,
            @InfoParam(ParamTag.RANGE) double range) {
        VecCoords nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (var face : FACES) {
            var point = hit.getFaces().get(face);
            if (point == null) continue;
            double distance = distance(origin, point);
            if (distance <= range && distance < nearestDistance) {
                nearest = point;
                nearestDistance = distance;
            }
        }
        return nearest;
    }
}
