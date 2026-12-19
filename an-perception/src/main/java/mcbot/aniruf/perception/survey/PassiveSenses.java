package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.survey.constant.SurveyLimits.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.perception.common.ObservationLimits;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.survey.domain.PassiveFrame;
import mcbot.aniruf.perception.survey.domain.PassiveVisionResult;
import mcbot.aniruf.perception.survey.domain.RecentView;
import mcbot.aniruf.perception.threat.ThreatObservation;
import mcbot.aniruf.perception.threat.domain.ThreatParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.vision.EntityRayBudget;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.server.ServerIdleListener;
import mcbot.platform.api.server.ServerIdleWindow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Per-session idle observation. No block grid, screenshot, task or model request. */
@RequiredArgsConstructor
public final class PassiveSenses implements ServerIdleListener {
    private static final Logger LOG = LoggerFactory.getLogger(PassiveSenses.class);
    private static final int DIAGNOSTIC_FRAMES = 128;
    private final AnirufSession session;
    private final EntityRead entities;
    private final VisionRead vision;
    private final SightMemory memory;
    private final Consumer<PassiveFrame> listener;
    private final Consumer<PassiveVisionResult> evidenceListener;
    @InfoParam(ParamTag.TIMESTAMP)
    private Long last, lastSkipped, lastWindow;
    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef evidenceBinding;
    @InfoParam(ParamTag.IDENTITY)
    private long evidenceVersion;
    private final long[] projectionTimes = new long[DIAGNOSTIC_FRAMES];
    private int projectedFrames, budgetLimitedFrames;

    public PassiveSenses(AnirufSession session, EntityRead entities, VisionRead vision, SightMemory memory,
            Consumer<PassiveFrame> listener) {
        this(session, entities, vision, memory, listener, null);
    }

    @Override
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public void onIdle(@InfoParam(ParamTag.CONSTRAINT) ServerIdleWindow window) {
        long tick = window.tick();
        boolean rewound = lastWindow != null && tick < lastWindow;
        if (rewound) {
            last = lastSkipped = null;
            memory.advance(null, tick);
        }
        if (evidenceListener != null) lastWindow = tick;
        boolean due = last == null || tick < last || tick - last >= PASSIVE_INTERVAL;
        boolean open = due && window.hasTime();
        if (!open && evidenceListener == null) return;
        var binding = session.bound().orElse(null);
        boolean changed = binding != evidenceBinding || rewound;
        if (!open) {
            if (changed) memory.advance(binding, tick);
            if (changed || due && (lastSkipped == null || lastSkipped != tick)) {
                var skipped = new PassiveVisionEvidence(binding, window, ++evidenceVersion);
                if (due) skipped.skipForBudget();
                lastSkipped = tick;
                evidenceBinding = binding;
                publish(skipped);
            }
            return;
        }
        last = tick;
        lastSkipped = null;
        evidenceBinding = binding;
        var evidence = evidenceListener == null ? null : new PassiveVisionEvidence(binding, window, ++evidenceVersion);
        try {
            listener.accept(read(window, binding, evidence));
        } catch (RuntimeException unavailable) {
            LOG.debug("perception.idle skip={}", unavailable.getClass().getSimpleName());
            listener.accept(null);
            if (evidence != null) evidence.interrupted();
        }
        if (evidence != null) publish(evidence);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private PassiveFrame read(@InfoParam(ParamTag.CONSTRAINT) ServerIdleWindow window,
            @InfoParam(ParamTag.REFERENCE) AnirufRef binding, @InfoParam(ParamTag.EVIDENCE) PassiveVisionEvidence evidence) {
        memory.advance(binding, window.tick());
        if (binding == null) return null;
        if (!window.hasTime()) {
            if (evidence != null) evidence.skipForBudget();
            return null;
        }
        var request = new VisionQueryParam(binding.entity());
        request.setMaxRange(PASSIVE_RANGE);
        request.setMaxHits(ENTITY_LIMIT);
        request.setCandidateLimit(PASSIVE_CANDIDATES);
        request.setHalfHorizontalFov(FRONT_HORIZONTAL_DEGREES / 2f);
        request.setHalfVerticalFov(FRONT_VERTICAL_DEGREES / 2f);
        request.setCheckLineOfSight(true);
        request.setMargin(ObservationLimits.margin(PASSIVE_RANGE, ENTITY_LIMIT));
        var rays = new EntityRayBudget(PASSIVE_RAYS, window::hasTime);
        request.setEntityRayBudget(rays);
        var visible = vision.query(request);
        if (!window.hasTime()) {
            if (evidence != null) evidence.skipForBudget();
            return null;
        }
        if (evidence != null) evidence.sampled(visible, rays.isTruncated());
        var frame = new SceneObservationFrame(window.tick(), visible.eye(), visible.yaw(), visible.pitch());
        var risks = memory.threats.assess(new ThreatParam(binding, window.tick(), visible));
        var motion = memory.visualMotion.sample(binding, window.tick(), visible.eye(), visible.supplement());
        memory.remember(SpatialSenses.project(binding, frame, visible.supplement(), Map.of(), null,
                PASSIVE_RANGE, motion, evidence));
        if (evidence != null) evidence.completedSpatialProjection();
        var contacts = new ArrayList<PassiveFrame.Contact>();
        Long now = null;
        for (int i = 0; i < Math.min(ENTITY_LIMIT, visible.entityHits().size()); i++) {
            if (!window.hasTime()) {
                if (evidence != null) evidence.limitCenter(true);
                break;
            }
            var hit = visible.entityHits().get(i);
            var ref = hit.entity();
            if (binding.entity().equals(ref) || !binding.dimensionKey().equals(ref.dimensionKey())) continue;
            var entity = entities.read(ref);
            if (entity == null || !entity.alive() || !ref.equals(entity.ref())) continue;
            long tick = entity.placement().worldGameTime();
            if (now != null && tick != now) {
                if (evidence != null) evidence.limitCenter(false);
                return null;
            }
            now = tick;
            var type = entity.identity().typeKey();
            memory.remember(ref, new RecentView.Sighting(window.tick(), type,
                    SurveyDirectionFilter.direction(frame, hit.hitPos()), hit.distance()));
            var assessment = risks.getAssessments().get(ref);
            var vigilance = risks.getVigilance().get(ref);
            var hostile = hit.hostileToObserver();
            contacts.add(new PassiveFrame.Contact(ref, type, entity.placement().position(), hostile, assessment,
                    vigilance, ThreatObservation.modeAtSample(assessment, vigilance, hostile)));
            if (evidence != null) evidence.center(hit, entity);
        }
        return contacts.isEmpty() ? null : new PassiveFrame(binding, window.tick(), now,
                visible.eye(), List.copyOf(contacts));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private void publish(@InfoParam(ParamTag.EVIDENCE) PassiveVisionEvidence evidence) {
        long start = System.nanoTime();
        evidenceListener.accept(evidence.snapshot());
        if (!LOG.isDebugEnabled()) return;
        projectionTimes[projectedFrames++] = evidence.collectionNanos() + System.nanoTime() - start;
        if (evidence.budgetLimited()) budgetLimitedFrames++;
        if (projectedFrames == DIAGNOSTIC_FRAMES) {
            Arrays.sort(projectionTimes);
            int p99 = (DIAGNOSTIC_FRAMES * 99 + 99) / 100 - 1;
            LOG.debug("perception.idle evidence frames={} source_limit={} budget_limited={} p99_nanos={}",
                    projectedFrames, ENTITY_LIMIT, budgetLimitedFrames, projectionTimes[p99]);
            projectedFrames = budgetLimitedFrames = 0;
        }
    }
}
