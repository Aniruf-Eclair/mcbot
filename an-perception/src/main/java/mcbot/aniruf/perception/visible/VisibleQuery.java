package mcbot.aniruf.perception.visible;

import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.vision.VisionField;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.aniruf.perception.common.ObservationLimits;
import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.aniruf.perception.visible.domain.VisibleParam;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.constant.VisionLimits;

/** The platform performs range and field filtering before line-of-sight tests. */
@RequiredArgsConstructor
public final class VisibleQuery implements AnirufQuery<VisibleParam, VisibleResult> {
    private final VisionQuery vision;

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public boolean supportsBlockRaySlices() {
        return vision.supportsBlockRaySlices();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.INTENTION})
    public VisionField startField(@InfoParam(ParamTag.GOAL) VisionParam request) {
        return vision.startField(request);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<VisibleResult> prepare(@InfoParam(ParamTag.GOAL) VisibleParam param) {
        var request = request(param);
        return frame -> QueryStep.ready(read(frame, request));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.INTENTION})
    public static VisionParam request(@InfoParam(ParamTag.GOAL) VisibleParam param) {
        ObservationLimits.range(param.getMaxRange());
        ObservationLimits.halfAngle(param.getHalfHorizontalFov());
        ObservationLimits.halfAngle(param.getHalfVerticalFov());
        int entities = param.getMaxEntities() == null ? 0 : param.getMaxEntities();
        int blocks = param.getMaxBlocks() == null ? 0 : param.getMaxBlocks();
        if (entities < 0 || entities > VisionLimits.MAX_ENTITY_HITS
                || blocks < 0 || blocks > VisionLimits.MAX_BLOCK_HITS || entities + blocks == 0) {
            throw new PerceptionException("Expected a bounded, nonempty set of vision scans");
        }
        var request = new VisionParam(param.getMaxRange(), param.getHalfHorizontalFov(), param.getHalfVerticalFov(),
                entities, blocks, false, null);
        if (entities > 0 && param.getHalfHorizontalFov() != null && param.getHalfHorizontalFov() == ObservationLimits.FRONT_HORIZONTAL / 2f
                && param.getHalfVerticalFov() != null && param.getHalfVerticalFov() == ObservationLimits.FRONT_VERTICAL / 2f) {
            request.setMargin(ObservationLimits.margin(param.getMaxRange(), entities));
        }
        return request;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public VisibleResult read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) VisionParam request) {
        var result = vision.read(frame, request);
        var sample = result.getObservation();
        return new VisibleResult(frame.tick(), sample,
                request.getMaxHits() > 0 && sample.entityHits().size() >= request.getMaxHits(),
                request.getMaxBlockHits() > 0 && sample.blockHits().size() >= request.getMaxBlockHits(),
                result.isEntityRaysTruncated());
    }
}
