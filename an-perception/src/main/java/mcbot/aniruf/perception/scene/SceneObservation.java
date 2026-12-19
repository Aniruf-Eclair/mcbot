package mcbot.aniruf.perception.scene;

import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.ENTITY_LIMIT;
import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.LANDMARK_LIMIT;
import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.RANGE;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.perception.block.BlockQuery;
import mcbot.aniruf.perception.block.domain.BlockView;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.environment.EnvironmentQuery;
import mcbot.aniruf.perception.environment.domain.EnvironmentResult;
import mcbot.aniruf.perception.nearby.NearbyQuery;
import mcbot.aniruf.perception.nearby.domain.NearbyEntityView;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.perception.nearby.domain.NearbyResult;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.scene.domain.SceneObservationParam;
import mcbot.aniruf.perception.scene.domain.SceneObservationResult;
import mcbot.aniruf.perception.scene.domain.SceneObservationResult.Cell;
import mcbot.aniruf.perception.scene.domain.SceneObservationResult.Contact;
import mcbot.aniruf.perception.scene.domain.SceneObservationResult.Landmark;
import mcbot.aniruf.perception.scene.enums.RelativeDirection;
import mcbot.aniruf.perception.visible.VisibleQuery;
import mcbot.aniruf.perception.visible.domain.VisibleParam;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** Bounded public projection of the same perception reads used by SceneQuery. */
@RequiredArgsConstructor
final class SceneObservation implements AnirufQuery<SceneObservationParam, SceneObservationResult> {
    private static final RelativeDirection[] DIRECTIONS = RelativeDirection.values();

    private final VisibleQuery visible;
    private final NearbyQuery nearby;
    private final EnvironmentQuery environment;
    private final BlockQuery blocks;
    private final SceneReferenceResolver references;

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<SceneObservationResult> prepare(@InfoParam(ParamTag.GOAL) SceneObservationParam param) {
        return new Cursor();
    }

    private final class Cursor implements QuerySampler<SceneObservationResult> {
        @InfoParam(ParamTag.GOAL)
        private final VisionParam field = VisibleQuery.request(new VisibleParam(RANGE, 60f, 45f,
                ENTITY_LIMIT, LANDMARK_LIMIT));
        @InfoParam(ParamTag.RANGE)
        private final NearbyParam radius = new NearbyParam(RANGE, ENTITY_LIMIT);
        @InfoParam(ParamTag.RESULT)
        private VisibleResult sight;
        private LandmarkRead landmarks;
        @InfoParam(ParamTag.RESULT)
        private EnvironmentResult surroundings;

        @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
        @Override
        public QueryStep<SceneObservationResult> sample(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            if (sight == null) {
                var seen = visible.read(frame, field);
                // Inspect only real ray hits, in the same tick as sight, before a nearby read can defer.
                landmarks = landmarks(frame, seen);
                sight = seen;
            }
            if (frame.remaining() == 0) return QueryStep.defer();
            if (surroundings == null) surroundings = environment.read(frame);
            var around = nearby.read(frame, radius);
            return QueryStep.ready(summarize(frame.self(), sight, around, surroundings, landmarks));
        }
    }

    @Value
    private static class LandmarkSample {
        @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
        BlockRef block;
        @InfoParam(ParamTag.TYPE)
        String typeKey;
        @InfoParam(ParamTag.POSITION)
        VecCoords point;
    }

    @Value
    private static class LandmarkRead {
        @InfoParam(ParamTag.EVIDENCE)
        List<LandmarkSample> samples;
        @InfoParam(ParamTag.TRUNCATED)
        boolean truncated;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private LandmarkRead landmarks(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.RESULT) VisibleResult sight) {
        var origin = sight.getObservation().eye();
        var landmarks = new ArrayList<LandmarkSample>();
        var unique = new HashSet<BlockRef>();
        for (var hit : sight.getObservation().blockHits().stream().limit(LANDMARK_LIMIT).toList()) {
            var target = hit.getBlock();
            if (!frame.self().dimensionKey().equals(target.dimensionKey()) || !unique.add(target)) continue;
            var point = nearestFace(hit, origin);
            if (point == null) continue;
            // A cached vision read can succeed with only a few units left in a busy frame.
            if (frame.remaining() == 0) return new LandmarkRead(landmarks, true);
            var block = blocks.inspect(frame, target);
            if (block.getStatus() == TerrainStatus.LOADED && Boolean.FALSE.equals(block.getAir())
                    && block.getTypeKey() != null) {
                landmarks.add(new LandmarkSample(target, block.getTypeKey(), point));
            }
        }
        return new LandmarkRead(landmarks, false);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static VecCoords nearestFace(@InfoParam(ParamTag.EVIDENCE) VisionBlockHit hit,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords origin) {
        VecCoords nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (var face : InteractBlockFace.values()) {
            var point = hit.getFaces().get(face);
            if (point == null) continue;
            double distance = distance(origin, point);
            if (distance <= RANGE && distance < nearestDistance) {
                nearest = point;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private SceneObservationResult summarize(
            @InfoParam(ParamTag.REFERENCE) AnirufRef binding,
            @InfoParam(ParamTag.RESULT) VisibleResult sight,
            @InfoParam(ParamTag.RESULT) NearbyResult around,
            @InfoParam(ParamTag.RESULT) EnvironmentResult environment, LandmarkRead landmarks) {
        var vision = sight.getObservation();
        var visionFrame = new SceneObservationFrame(sight.getSampleTick(), vision.eye(), vision.yaw(), vision.pitch());
        var nearbyFrame = new SceneObservationFrame(around.getSampleTick(), around.getOrigin(),
                around.getYaw(), around.getPitch());
        boolean dimensionKnown = environment.getFeet().getStatus() != TerrainStatus.UNKNOWN_DIMENSION;
        var index = new LinkedHashMap<EntityRef, NearbyEntityView>();
        for (var entry : around.getEntities()) index.put(entry.getLocation().getEntity(), entry);

        var contacts = new ArrayList<Contact>();
        var visibleRefs = new HashSet<EntityRef>();
        for (var hit : vision.entityHits().stream().limit(ENTITY_LIMIT).toList()) {
            var ref = hit.entity();
            if (!observedIdentity(binding, ref) || !visibleRefs.add(ref)) continue;
            var near = index.remove(ref);
            if (near != null && nearbyFrame.getSampleTick().equals(visionFrame.getSampleTick())) {
                var location = near.getLocation();
                contacts.add(contact(binding, ref, nearbyFrame, location.getPosition(), location.getDistance(),
                        near, Visibility.VISIBLE, dimensionKnown));
            } else {
                contacts.add(contact(binding, ref, visionFrame, hit.hitPos(), hit.distance(),
                        near, Visibility.VISIBLE, dimensionKnown));
            }
        }
        for (var entry : index.values()) {
            var location = entry.getLocation();
            var ref = location.getEntity();
            if (!observedIdentity(binding, ref)) continue;
            contacts.add(contact(binding, ref, nearbyFrame, location.getPosition(), location.getDistance(),
                    entry, Visibility.NOT_OBSERVED, dimensionKnown));
        }

        var locations = landmarks.getSamples().stream().map(landmark -> {
            var point = landmark.getPoint();
            var id = dimensionKnown
                    ? references.landmark(binding, visionFrame, point, landmark.getBlock(), landmark.getTypeKey()) : null;
            return new Landmark(landmark.getTypeKey(), distance(visionFrame.getOrigin(), point),
                    direction(visionFrame, point), id);
        }).toList();
        return new SceneObservationResult(environment.getSampleTick(),
                cell(environment.getBelowFeet()), cell(environment.getFeet()),
                cell(environment.getHead()), cell(environment.getOverhead()),
                around.getSampleTick(), around.isTruncated(), around.getMissingPositions(), sight.getSampleTick(),
                sight.isEntityLimitReached(), sight.isEntityRaysTruncated(), List.copyOf(contacts),
                sight.isBlockLimitReached(), landmarks.isTruncated(), locations);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private Contact contact(
            @InfoParam(ParamTag.REFERENCE) AnirufRef binding,
            @InfoParam(ParamTag.REFERENCE) EntityRef ref,
            @InfoParam(ParamTag.EVIDENCE) SceneObservationFrame frame,
            @InfoParam(ParamTag.POSITION) VecCoords point,
            @InfoParam(ParamTag.DISTANCE)
            double distance,
                    @InfoParam(ParamTag.EVIDENCE) NearbyEntityView near,
                    @InfoParam(ParamTag.VISIBILITY) Visibility visibility, boolean dimensionKnown) {
        var snapshot = near == null ? null : near.getSnapshot();
        var type = snapshot == null ? null : snapshot.identity().typeKey();
        boolean located = distance >= 0 && distance <= RANGE
                && Double.isFinite(point.x()) && Double.isFinite(point.y()) && Double.isFinite(point.z());
        var id = dimensionKnown && located ? references.entity(binding, frame, ref) : null;
        return new Contact(type, located ? distance : null, visibility, frame.getSampleTick(),
                located ? direction(frame, point) : null, id);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static boolean observedIdentity(@InfoParam(ParamTag.REFERENCE) AnirufRef binding,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef entity) {
        return !binding.uuid().equals(entity.uuid()) && binding.dimensionKey().equals(entity.dimensionKey());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static double distance(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords origin,
            @InfoParam(ParamTag.POSITION) VecCoords point) {
        return Math.hypot(Math.hypot(point.x() - origin.x(), point.z() - origin.z()), point.y() - origin.y());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static RelativeDirection direction(
            @InfoParam(ParamTag.EVIDENCE) SceneObservationFrame frame,
            @InfoParam(ParamTag.POSITION) VecCoords point) {
        var origin = frame.getOrigin();
        double dx = point.x() - origin.x();
        double dz = point.z() - origin.z();
        double dy = point.y() - origin.y();
        if (!Double.isFinite(dx) || !Double.isFinite(dz) || !Double.isFinite(dy)) return null;
        if (dx == 0 && dz == 0) {
            if (dy > 0) return RelativeDirection.ABOVE;
            if (dy < 0) return RelativeDirection.BELOW;
            return RelativeDirection.HERE;
        }
        var yaw = frame.getYaw();
        if (yaw == null || !Float.isFinite(yaw)) return null;
        double bearing = Math.toDegrees(Math.atan2(-dx, dz));
        int sector = (int) Math.round((bearing - yaw % 360) / 45);
        return DIRECTIONS[Math.floorMod(sector, 8)];
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static Cell cell(@InfoParam(ParamTag.SUBJECT) BlockView block) {
        return new Cell(block.getStatus(), block.getTypeKey(), block.getAir());
    }
}
