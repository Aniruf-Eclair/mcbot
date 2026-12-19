package mcbot.aniruf.reach;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.reach.domain.ReachParam;
import mcbot.aniruf.reach.domain.ReachResult;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Sampled block reach from the current eye, independent of the current crosshair direction. */
@RequiredArgsConstructor
public final class ReachQuery implements AnirufQuery<ReachParam, ReachResult> {
    private final VisionQuery vision;

    @InfoMethod({MethodTag.INTERACTION, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<ReachResult> prepare(@InfoParam(ParamTag.GOAL) ReachParam param) {
        return frame -> QueryStep.ready(read(frame, param));
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.OBSERVATION})
    public ReachResult read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) ReachParam param) {
        var target = AnirufException.required(param.getTarget(), "target");
        double range = AnirufException.required(param.getMaxRange(), "maxRange");
        var probe = new VisionParam(range, null, null, 0, 0, false, target);
        var view = vision.read(frame, probe).getObservation();
        for (var hit : view.blockHits()) {
            if (target.equals(hit.getBlock()) && hit.getDistance() <= range && !hit.getFaces().isEmpty()) {
                return new ReachResult(frame.tick(), view.eye(), target, true, hit.getDistance(), hit.getFaces());
            }
        }
        return new ReachResult(frame.tick(), view.eye(), target, false, null, Map.of());
    }
}
