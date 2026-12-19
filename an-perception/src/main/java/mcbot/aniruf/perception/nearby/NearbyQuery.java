package mcbot.aniruf.perception.nearby;

import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.perception.nearby.domain.NearbyEntityView;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.perception.nearby.domain.NearbyResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntitySnapshot;

@RequiredArgsConstructor
public final class NearbyQuery implements AnirufQuery<NearbyParam, NearbyResult> {
    private final NearbyScan scan;
    private final EntityRead entities;

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<NearbyResult> prepare(@InfoParam(ParamTag.GOAL) NearbyParam param) {
        NearbyScan.validate(param);
        return frame -> QueryStep.ready(read(frame, param));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    public NearbyResult read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) NearbyParam param) {
        var sample = scan.read(frame, param);
        var candidates = sample.getCandidates();
        int count = Math.min(candidates.size(), param.getLimit());
        var matches = new ArrayList<NearbyEntityView>(count);
        for (int i = 0; i < count; i++) {
            var location = candidates.get(i);
            var ref = location.getEntity();
            var snapshot = frame.read(EntitySnapshot.class, List.of(entities, ref), 1, () -> entities.read(ref));
            matches.add(new NearbyEntityView(location, snapshot));
        }
        var view = scan.observer(frame).view().orElse(null);
        return new NearbyResult(frame.tick(), sample.getOrigin(), view == null ? null : view.yaw(),
                view == null ? null : view.pitch(), List.copyOf(matches),
                sample.isTruncated() || candidates.size() > count, sample.getMissingPositions());
    }
}
