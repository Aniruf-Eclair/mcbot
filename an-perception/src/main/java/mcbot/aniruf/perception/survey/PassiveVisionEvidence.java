package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.survey.constant.SurveyLimits.ENTITY_LIMIT;
import static mcbot.aniruf.perception.events.enums.EvidenceCoverage.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Value;
import mcbot.aniruf.perception.events.EvidenceAssociation;
import mcbot.aniruf.perception.events.enums.EvidenceRange;
import mcbot.aniruf.perception.events.enums.WorldSector;
import mcbot.aniruf.perception.survey.domain.PassiveVisionResult.Central;
import mcbot.aniruf.perception.survey.domain.PassiveVisionResult.Impression;
import mcbot.aniruf.perception.survey.domain.PassiveVisionResult.Source;
import mcbot.aniruf.perception.survey.domain.PassiveVisionResult;
import mcbot.aniruf.perception.survey.enums.EvidenceStrength;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.server.ServerIdleWindow;

/** Projects only facts already collected by the original passive scan. */
final class PassiveVisionEvidence {
    @InfoParam(SUBJECT) private final AnirufRef binding;
    @InfoParam(CONSTRAINT) private final ServerIdleWindow window;
    @InfoParam(IDENTITY) private final long version;
    @InfoParam(EVIDENCE) private final List<CentralSample> center = new ArrayList<>();
    @InfoParam(VELOCITY) private final Map<EntityRef, VecCoords> nativeMotion = new HashMap<>();
    @InfoParam(EVIDENCE) private final List<ImpressionSample> peripheral = new ArrayList<>();
    @InfoParam(EVIDENCE) private final List<ImpressionSample> intuition = new ArrayList<>();
    @InfoParam(EVIDENCE) private VisionQueryResult vision;
    @InfoParam(TRUNCATED) private boolean centerTruncated, peripheralTruncated, intuitionTruncated;
    @InfoParam(LIMITATION) private boolean budgetLimited;
    private boolean spatialProjected;
    private long nextId;
    private long collectionNanos;

    @Value
    private static class CentralSample {
        @InfoParam(EVIDENCE) VisionEntityHit hit;
        @InfoParam(EVIDENCE) EntitySnapshot entity;
    }

    @Value
    private static class ImpressionSample {
        @InfoParam(REFERENCE) EntityRef ref;
        @InfoParam(POSITION) VecCoords point;
        @InfoParam(RANGE) EvidenceRange range;
        @InfoParam(CONFIDENCE) EvidenceStrength strength;
        @InfoParam(TREND) Boolean approaching;
        @InfoParam(VELOCITY) VecCoords velocity;
    }

    PassiveVisionEvidence(@InfoParam(SUBJECT) AnirufRef binding, @InfoParam(CONSTRAINT) ServerIdleWindow window,
            @InfoParam(IDENTITY) long version) {
        this.binding = binding;
        this.window = window;
        this.version = version;
        nextId = version * 3 * ENTITY_LIMIT;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void sampled(@InfoParam(EVIDENCE) VisionQueryResult vision, @InfoParam(TRUNCATED) boolean raysTruncated) {
        this.vision = vision;
        // The native hit cap does not report overflow separately. A full list may have omitted hits.
        budgetLimited |= raysTruncated;
        centerTruncated = raysTruncated || vision.entityHits().size() >= ENTITY_LIMIT;
        peripheralTruncated = intuitionTruncated = raysTruncated || vision.supplement().isPartial();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void completedSpatialProjection() {
        spatialProjected = true;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void interrupted() {
        if (vision == null) return;
        limitCenter(false);
        if (!spatialProjected) peripheralTruncated = intuitionTruncated = true;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void limitCenter(@InfoParam(REASON) boolean budgetLimited) {
        centerTruncated = true;
        this.budgetLimited |= budgetLimited;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void skipForBudget() {
        budgetLimited = true;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.MOVEMENT})
    void centralVelocity(@InfoParam(REFERENCE) EntityRef ref, @InfoParam(VELOCITY) VecCoords velocity) {
        long start = System.nanoTime();
        if (velocity != null && nativeMotion.size() < ENTITY_LIMIT) nativeMotion.put(ref, velocity);
        collectionNanos += System.nanoTime() - start;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void center(@InfoParam(EVIDENCE) VisionEntityHit hit, @InfoParam(EVIDENCE) EntitySnapshot entity) {
        long start = System.nanoTime();
        if (center.size() == ENTITY_LIMIT) limitCenter(false);
        else center.add(new CentralSample(hit, entity));
        collectionNanos += System.nanoTime() - start;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.CONTACT})
    void impression(@InfoParam(REFERENCE) EntityRef ref, @InfoParam(POSITION) VecCoords point,
            @InfoParam(RANGE) EvidenceRange range, @InfoParam(CONFIDENCE) EvidenceStrength strength,
            @InfoParam(TREND) Boolean approaching, @InfoParam(VELOCITY) VecCoords velocity,
            @InfoParam(VISIBILITY) boolean seen) {
        long start = System.nanoTime();
        var batch = seen ? peripheral : intuition;
        if (batch.size() < ENTITY_LIMIT) {
            batch.add(new ImpressionSample(ref, point, range, strength, approaching, velocity));
        }
        else if (seen) peripheralTruncated = true;
        else intuitionTruncated = true;
        collectionNanos += System.nanoTime() - start;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    PassiveVisionResult snapshot() {
        var direct = new ArrayList<Central>();
        for (var sample : center) {
            if (!window.hasTime()) {
                limitCenter(true);
                break;
            }
            var hit = sample.getHit();
            var point = hit.hitPos();
            var entity = sample.getEntity();
            var velocity = nativeMotion.getOrDefault(hit.entity(), entity.kinematics().velocity());
            direct.add(new Central(++nextId, EvidenceAssociation.key(binding, hit.entity()),
                    new VecCoords(point.x(), point.y(), point.z()), EvidenceRange.at(hit.distance()),
                    entity.identity().typeKey(), hit.hostileToObserver(),
                    ContactMotion.continuous(velocity) ? velocity : null));
        }
        return new PassiveVisionResult(binding, binding == null ? null : binding.dimensionKey(), window.tick(), version,
                vision == null ? null : vision.eye(), vision == null ? null : vision.yaw(),
                vision == null ? null : vision.pitch(), source(direct, centerTruncated),
                impressions(peripheral, peripheralTruncated), impressions(intuition, intuitionTruncated));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.CONTACT})
    private Source<Impression> impressions(@InfoParam(EVIDENCE) List<ImpressionSample> batch,
            @InfoParam(TRUNCATED) boolean truncated) {
        var rows = new ArrayList<Impression>();
        for (var sample : batch) {
            if (!window.hasTime()) {
                skipForBudget();
                truncated = true;
                break;
            }
            var velocity = sample.getVelocity();
            rows.add(new Impression(++nextId, EvidenceAssociation.key(binding, sample.getRef()),
                    WorldSector.between(vision.eye(), sample.getPoint()), sample.getRange(),
                    sample.getStrength(), sample.getApproaching(),
                    velocity != null && ContactMotion.continuous(velocity) ? velocity : null));
        }
        return source(rows, truncated);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private <T> Source<T> source(@InfoParam(EVIDENCE) List<T> rows, @InfoParam(TRUNCATED) boolean truncated) {
        return new Source<>(vision == null ? SKIPPED : truncated ? PARTIAL : COMPLETE, truncated, List.copyOf(rows));
    }

    long collectionNanos() { return collectionNanos; }

    boolean budgetLimited() { return budgetLimited; }
}
