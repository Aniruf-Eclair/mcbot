package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.survey.constant.SurveyLimits.ENTITY_LIMIT;
import static mcbot.aniruf.perception.survey.constant.SurveyLimits.ENTITY_RAYS;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.group.GroupQuery;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.perception.nearby.domain.NearbyResult;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.survey.domain.ContactView;
import mcbot.aniruf.perception.visible.VisibleQuery;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.aniruf.vision.domain.VisionSliceParam;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.aniruf.perception.threat.ThreatObservation;
import mcbot.aniruf.perception.threat.domain.ThreatResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionContact;

final class ContactSurvey {
    private static VecCoords delta(VecCoords eye, VecCoords target) {
        if (eye == null || target == null) return null;
        return VecCoords.of(target.x() - eye.x(), target.y() - eye.y(), target.z() - eye.z());
    }
    private ContactSurvey() {}

    @InfoMethod({MethodTag.ITEM, MethodTag.OBSERVATION})
    static ContactView.Drops drops(PerceptionQueries queries, @InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.RANGE) double radius) {
        var result = queries.getDrop().read(frame, new NearbyParam(radius, ENTITY_LIMIT));
        var view = queries.getPosture().snapshot(frame).view().orElse(null);
        var pose = new SceneObservationFrame(result.getSampleTick(), result.getOrigin(),
                view == null ? null : view.yaw(), view == null ? null : view.pitch());
        var items = result.getDrops().stream().map(item -> {
            var where = item.getLocation();
            return new ContactView.Drop(item.getItemId(), item.getCount(), where.getPosition(), where.getDistance(),
                    SurveyDirectionFilter.direction(pose, where.getPosition()));
        }).toList();
        return new ContactView.Drops(result.getSampleTick(), items, result.isTruncated(), result.getMissingPositions());
    }

    /** Worker only. Only aggregate the membership of the last partition, not earlier sightings. */
    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.ASSESSMENT})
    static ContactView.Groups groups(@InfoParam(ParamTag.EVIDENCE) List<NearbyResult> samples) {
        var result = GroupQuery.analyze(samples);
        var types = new HashMap<EntityRef, String>();
        for (var row : samples.get(samples.size() - 1).getEntities()) {
            types.put(row.getSnapshot().ref(), row.getSnapshot().identity().typeKey());
        }
        var clusters = result.getGroups().stream().limit(ENTITY_LIMIT).map(row -> {
            var set = row.getGroup();
            var counts = new LinkedHashMap<String, Integer>();
            for (var ref : set.members()) {
                var type = types.get(ref);
                if (type != null) counts.merge(type, 1, Integer::sum);
            }
            var profile = set.profile();
            return new ContactView.Group(set.memberCount(), Map.copyOf(counts), profile.center(), profile.radius(),
                    profile.direction().orElse(null), List.copyOf(row.getMotion().getKinds()));
        }).toList();
        return new ContactView.Groups(result.getSampleTicks(), clusters,
                result.isTruncated() || result.getGroups().size() > clusters.size(), result.getMissingPositions(),
                result.getUnassigned());
    }

    /** An explicit threat query alone needs only the bounded entity field, never a block panorama. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    static VisibleResult field(VisibleQuery visible, @InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) VisionParam request) {
        if (!visible.supportsBlockRaySlices()) return visible.read(frame, request);
        if (frame.remaining() < ENTITY_RAYS) return null;
        var slice = visible.startField(request).read(frame, new VisionSliceParam(0, ENTITY_RAYS),
                SurveyTiming.budget(frame)).orElse(null);
        if (slice == null) return null;
        return new VisibleResult(slice.getSampleTick(), slice.getObservation(),
                slice.getObservation().entityHits().size() >= ENTITY_LIMIT, false, slice.isEntityRaysTruncated());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    static ContactView.Threats threats(@InfoParam(ParamTag.EVIDENCE) VisibleResult sight,
            @InfoParam(ParamTag.REFERENCE) AnirufRef binding, SceneReferenceResolver references,
            @InfoParam(ParamTag.REFERENCE) Map<EntityRef, String> visible,
            @InfoParam(ParamTag.THREAT) ThreatResult risks) {
        var vision = sight.getObservation();
        var pose = new SceneObservationFrame(sight.getSampleTick(), vision.eye(), vision.yaw(), vision.pitch());
        var details = new HashMap<EntityRef, VisionContact>();
        for (var row : vision.supplement().getContacts()) if (row.isCentral()) details.put(row.getEntity(), row);
        var threats = new ArrayList<ContactView.Threat>();
        int unknown = 0;
        for (var hit : vision.entityHits().stream().limit(ENTITY_LIMIT).toList()) {
            var ref = hit.entity();
            if (ref.uuid().equals(binding.uuid()) || !ref.dimensionKey().equals(binding.dimensionKey())
                    || visible != null && !visible.containsKey(ref)) continue;
            var detail = details.get(ref);
            Boolean targeting = detail == null ? null : detail.getTargetingObserver();
            var assessment = risks.getAssessments().get(ref);
            var mode = ThreatObservation.modeAtSample(assessment, null, hit.hostileToObserver());
            if (assessment == null && mode == null) {
                if (hit.hostileToObserver() == null) unknown++;
                continue;
            }
            var id = visible == null ? references.entity(binding, pose, ref) : visible.get(ref);
            VecCoords velocity = detail == null ? null : detail.getVelocity();
            Long velocityTick = velocity == null ? null : sight.getSampleTick();
            threats.add(new ContactView.Threat(detail == null ? null : detail.getType(), id, hit.distance(),
                    SurveyDirectionFilter.direction(pose, hit.hitPos()), hit.hostileToObserver(), targeting,
                    assessment, mode, delta(vision.eye(), hit.hitPos()), velocity, velocityTick));
        }
        threats.sort(java.util.Comparator.comparingInt((ContactView.Threat t) -> t.getAssessment() == null ? 0
                : t.getAssessment().getScore()).reversed());
        return new ContactView.Threats(sight.getSampleTick(), List.copyOf(threats), unknown,
                sight.isEntityLimitReached() || sight.isEntityRaysTruncated());
    }
}
