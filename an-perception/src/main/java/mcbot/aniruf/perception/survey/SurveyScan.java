package mcbot.aniruf.perception.survey;

import java.util.Map;
import mcbot.platform.api.entity.EntityRef;
import static mcbot.aniruf.perception.survey.constant.SurveyLimits.*;

import java.util.function.BooleanSupplier;
import lombok.Getter;
import mcbot.aniruf.perception.block.BlockQuery;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.vision.VisionField;
import mcbot.aniruf.vision.domain.VisionSliceParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.aniruf.perception.threat.domain.ThreatParam;
import mcbot.aniruf.perception.threat.domain.ThreatResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.raycast.WorldRaycastRead;

/** One attempt, server thread only. Only the detached landmark samples cross a probe boundary. */
final class SurveyScan {
    private final VisionField field;
    @InfoParam(ParamTag.CONSTRAINT)
    private final PerceptionParam param;
    private final SurveyTiming timing;
    private final SightMemory memory;
    @InfoParam(ParamTag.THREAT)
    @Getter private ThreatResult risks;
    @InfoParam(ParamTag.TREND)
    @Getter private Map<EntityRef, Boolean> approach;
    @InfoParam(ParamTag.EVIDENCE)
    @Getter private SurveyLandmarks samples;
    @InfoParam(ParamTag.STATUS)
    private boolean panoramaDone, gridDone, detailsDone;
    @InfoParam(ParamTag.REASON)
    @Getter private String partial;

    SurveyScan(VisionField field, @InfoParam(ParamTag.CONSTRAINT) PerceptionParam param, SurveyTiming timing,
            SightMemory memory) {
        this.memory = memory;
        this.field = field;
        this.param = param;
        this.timing = timing;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    boolean current(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, PostureQuery posture) {
        if (samples == null) return true;
        var live = posture.snapshot(frame).view().orElse(null);
        var origin = samples.getView();
        // The platform posture may round eye coordinates; angles wrap at ±180°.
        return live != null
                && SurveyDirectionFilter.distance(live.eyePosition(), origin.getOrigin()) <= EYE_TOLERANCE
                && Math.abs(Math.IEEEremainder(live.yaw() - origin.getYaw(), 360)) <= ANGLE_TOLERANCE
                && Math.abs(live.pitch() - origin.getPitch()) <= ANGLE_TOLERANCE;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    boolean finished() {
        return samples != null && samples.getRead() != null;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    QueryStep<PerceptionResult> advance(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.DURATION) long age, WorldRaycastRead rays, BlockQuery blocks) {
        if (samples == null || !samples.selected()) {
            if (age < GRID_TICKS) sample(frame, rays, blocks, false);
            if (!gridDone || !panoramaDone) {
                if (age < GRID_TICKS || samples == null) return QueryStep.defer();
                partial = "RAY_BUDGET";
            }
            return QueryStep.probe(samples, SurveyLandmarks::mergeAndSelect);
        }
        if (age < INSPECTION_TICKS) sample(frame, rays, blocks, false);
        if (!detailsDone) {
            if (age < INSPECTION_TICKS) return QueryStep.defer();
            partial = "DETAIL_BUDGET";
        }
        return QueryStep.probe(samples, SurveyLandmarks::group);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void sample(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, WorldRaycastRead rays,
            BlockQuery blocks, boolean idle) {
        if (detailsDone || (gridDone && panoramaDone && !samples.selected())) return;
        var open = SurveyTiming.budget(frame);
        if (!open.getAsBoolean()) return;
        if (samples != null && samples.selected()) {
            long start = System.nanoTime();
            int before = frame.remaining();
            try {
                detailsDone = samples.inspect(frame, blocks, open);
            } finally {
                timing.details(start, before - frame.remaining());
            }
            return;
        }
        // Bind the real eye first. Give the sparse panorama a chance before the rest of the grid.
        int quota = FRONT_RAYS;
        if (samples != null && !panoramaDone) {
            long start = System.nanoTime();
            int before = frame.remaining();
            try {
                panoramaDone = samples.panorama(frame, rays, open);
            } finally {
                int used = before - frame.remaining();
                quota -= used;
                timing.panorama(start, used, idle);
            }
        }
        if (!gridDone) grid(frame, open, idle, quota);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private void grid(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame, BooleanSupplier open, boolean idle,
            @InfoParam(ParamTag.CONSTRAINT) int quota) {
        if (samples == null && frame.remaining() < ENTITY_RAYS) return;
        long start = System.nanoTime();
        var limits = new VisionSliceParam(quota, samples == null ? ENTITY_RAYS : 0);
        var slice = field.read(frame, limits, open).orElse(null);
        timing.field(start, slice, idle);
        if (slice == null) return;
        var view = slice.getObservation();
        if (samples == null) {
            risks = memory.threats.assess(new ThreatParam(frame.self(), slice.getSampleTick(), view));
            approach = memory.visualMotion.sample(frame.self(), slice.getSampleTick(), view.eye(), view.supplement());
            var first = new VisibleResult(slice.getSampleTick(), view,
                    view.entityHits().size() >= ENTITY_LIMIT, false, slice.isEntityRaysTruncated());
            samples = new SurveyLandmarks(frame.self().dimensionKey(), param, first);
        } else {
            samples.append(view.blockHits());
        }
        gridDone = slice.isBlockComplete();
    }
}
