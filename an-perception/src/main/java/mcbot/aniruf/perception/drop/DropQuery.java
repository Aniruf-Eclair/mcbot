package mcbot.aniruf.perception.drop;

import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.perception.drop.domain.DropParam;
import mcbot.aniruf.perception.drop.domain.DropResult;
import mcbot.aniruf.perception.drop.domain.DropView;
import mcbot.aniruf.perception.nearby.NearbyScan;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.detail.EntityDetailRead;

@RequiredArgsConstructor
public final class DropQuery implements AnirufQuery<DropParam, DropResult> {
    private final NearbyScan scan;
    private final EntityDetailRead details;

    @InfoMethod({MethodTag.ITEM, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<DropResult> prepare(@InfoParam(ParamTag.GOAL) DropParam param) {
        var range = range(param);
        return frame -> QueryStep.ready(read(frame, range));
    }

    @InfoMethod({MethodTag.ITEM, MethodTag.OBSERVATION})
    public static NearbyParam range(@InfoParam(ParamTag.GOAL) DropParam param) {
        var range = new NearbyParam(param.getRadius(), param.getLimit());
        NearbyScan.validate(range);
        return range;
    }

    @InfoMethod({MethodTag.ITEM, MethodTag.OBSERVATION})
    public DropResult read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.RANGE) NearbyParam range) {
        var sample = scan.read(frame, range);
        var drops = new ArrayList<DropView>();
        var candidates = sample.getCandidates();
        int index = 0;
        while (index < candidates.size() && drops.size() < range.getLimit()) {
            var location = candidates.get(index++);
            var drop = frame.read(DropView.class, List.of(details, location), 1,
                    () -> details.droppedItem(location.getEntity())
                            .map(stack -> new DropView(location, stack.getItemId(), stack.getCount()))
                            .orElse(null));
            if (drop != null) drops.add(drop);
        }
        return new DropResult(frame.tick(), sample.getOrigin(), List.copyOf(drops),
                sample.isTruncated() || index < candidates.size(), sample.getMissingPositions());
    }
}
