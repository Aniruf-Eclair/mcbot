package mcbot.aniruf.vision;

import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.aniruf.vision.domain.VisionResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.EntityRayBudget;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.constant.VisionLimits;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;

/** Uses the bound body's view. A sliced field can only resume from its own first observation. */
@RequiredArgsConstructor
public final class VisionQuery implements AnirufQuery<VisionParam, VisionResult> {
    private final VisionRead vision;

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<VisionResult> prepare(@InfoParam(ParamTag.GOAL) VisionParam param) {
        return frame -> QueryStep.ready(read(frame, param));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public boolean supportsBlockRaySlices() {
        return vision.supportsBlockRaySlices();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.INTENTION})
    public VisionField startField(@InfoParam(ParamTag.GOAL) VisionParam param) {
        if (!supportsBlockRaySlices()) throw AnirufException.invalidState("Vision reader does not support field slices");
        if (param.isPickRay() || param.getBlockTarget() != null) {
            throw AnirufException.invalidArgument("Use a single read for a pick or target");
        }
        return new VisionField(vision, request(param));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.INTENTION})
    private static VisionParam request(@InfoParam(ParamTag.GOAL) VisionParam param) {
        // Private, stable key. Caller timestamps and platform mutations cannot affect it.
        var copy = new VisionParam(AnirufException.required(param.getMaxRange(), "maxRange"),
                param.getHalfHorizontalFov(), param.getHalfVerticalFov(),
                param.getMaxHits() == null ? 0 : param.getMaxHits(),
                param.getMaxBlockHits() == null ? 0 : param.getMaxBlockHits(), param.isPickRay(), param.getBlockTarget());
        copy.setMargin(param.getMargin());
        return copy;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public VisionResult read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) VisionParam param) {
        var key = request(param);
        int fixed = fixedRays(key);
        // Reserve pick and block coverage first. Charge and enforce the same cap on entity casts.
        int entityRays = key.getMaxHits() > 0
                ? Math.min(QueryLimits.ENTITY_RAYS_PER_SCAN, Math.max(1, frame.maxRead() - fixed)) : 0;
        var sample = frame.read(VisionResult.class, List.of(vision, key), Math.max(1, fixed + entityRays),
                () -> observe(frame, key, entityRays));
        return new VisionResult(frame.tick(), sample.getObservation(), sample.isEntityRaysTruncated());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    static VisionQueryParam probe(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) VisionParam param) {
        var probe = new VisionQueryParam(frame.self().entity());
        probe.setMaxRange(param.getMaxRange());
        probe.setHalfHorizontalFov(param.getHalfHorizontalFov());
        probe.setHalfVerticalFov(param.getHalfVerticalFov());
        probe.setMaxHits(param.getMaxHits());
        probe.setMargin(param.getMargin());
        probe.setMaxBlockHits(param.getMaxBlockHits());
        probe.setCheckLineOfSight(true);
        probe.setPickRay(param.isPickRay());
        probe.setBlockTarget(param.getBlockTarget());
        return probe;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private VisionResult observe(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) VisionParam param, @InfoParam(ParamTag.CONSTRAINT) int entityRays) {
        var probe = probe(frame, param);
        var budget = entityRays == 0 ? null : new EntityRayBudget(entityRays);
        probe.setEntityRayBudget(budget);
        return new VisionResult(frame.tick(), detach(vision.query(probe)), budget != null && budget.isTruncated());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    static VisionQueryResult detach(@InfoParam(ParamTag.EVIDENCE) VisionQueryResult raw) {
        var hits = raw.blockHits().stream().map(hit -> new VisionBlockHit(
                hit.getBlock(), hit.getDistance(), Map.copyOf(hit.getFaces()), hit.getHasBlockEntity())).toList();
        var result = new VisionQueryResult(raw.eye(), raw.yaw(), raw.pitch(), raw.pick(),
                List.copyOf(raw.entityHits()), hits);
        result.supplement().setContacts(List.copyOf(raw.supplement().getContacts()));
        result.supplement().setObserverVelocity(raw.supplement().getObserverVelocity());
        result.supplement().setObserverDefense(raw.supplement().getObserverDefense());
        result.supplement().setPartial(raw.supplement().isPartial());
        return result;
    }

    /** A target scans six 3x3 grids. The full field adds a centre ray to the angular grid. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static int fixedRays(@InfoParam(ParamTag.GOAL) VisionParam param) {
        int units = param.isPickRay() ? 1 : 0;
        if (param.getBlockTarget() != null) units += 6 * 3 * 3;
        else if (param.getMaxBlockHits() > 0) {
            units += (VisionLimits.HORIZONTAL_STEPS + 1) * (VisionLimits.VERTICAL_STEPS + 1) + 1;
        }
        return units;
    }
}
