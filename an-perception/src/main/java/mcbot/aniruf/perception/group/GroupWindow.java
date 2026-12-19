package mcbot.aniruf.perception.group;

import java.util.ArrayList;
import java.util.List;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.aniruf.perception.group.domain.GroupParam;
import mcbot.aniruf.perception.nearby.NearbyQuery;
import mcbot.aniruf.perception.nearby.NearbyScan;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.perception.nearby.domain.NearbyResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.entitySet.motion.constant.EntitySetMotionDefaults;

/** Request-local sampling cursor. A frame is appended only after all of its live reads succeed. */
public final class GroupWindow {
    private final NearbyQuery nearby;
    @InfoParam(ParamTag.RANGE)
    private final NearbyParam range;
    @InfoParam(ParamTag.QUANTITY)
    private final int count;
    @InfoParam(ParamTag.EVIDENCE)
    private final List<NearbyResult> samples = new ArrayList<>();

    GroupWindow(NearbyQuery nearby, @InfoParam(ParamTag.GOAL) GroupParam param) {
        this.nearby = nearby;
        this.range = param.getNearby();
        NearbyScan.validate(range);
        this.count = param.getSampleCount() == null ? 1 : param.getSampleCount();
        if (count < 1 || count > EntitySetMotionDefaults.HISTORY_WINDOW_TICKS) {
            throw new PerceptionException("Group sample count must be in [1, "
                    + EntitySetMotionDefaults.HISTORY_WINDOW_TICKS + "]");
        }
    }

    /** Called once per server tick. A null return yields until the next slice. */
    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION})
    public List<NearbyResult> sample(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        samples.add(nearby.read(frame, range));
        return samples.size() == count ? List.copyOf(samples) : null;
    }
}
