package mcbot.aniruf.perception.group;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.perception.group.domain.GroupParam;
import mcbot.aniruf.perception.group.domain.GroupResult;
import mcbot.aniruf.perception.group.domain.GroupView;
import mcbot.aniruf.perception.nearby.NearbyQuery;
import mcbot.aniruf.perception.nearby.domain.NearbyEntityView;
import mcbot.aniruf.perception.nearby.domain.NearbyResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.EntitySetTracker;
import mcbot.platform.api.entity.entitySet.constant.EntitySetTrackingDefaults;
import mcbot.platform.api.entity.entitySet.motion.EntitySetMotionAnalyzer;
import mcbot.platform.api.entity.entitySet.motion.EntitySetMotionHistory;

@RequiredArgsConstructor
public final class GroupQuery implements AnirufQuery<GroupParam, GroupResult> {
    private final NearbyQuery nearby;

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<GroupResult> prepare(@InfoParam(ParamTag.GOAL) GroupParam param) {
        var window = window(param);
        return frame -> {
            var samples = window.sample(frame);
            return samples == null ? QueryStep.defer() : QueryStep.compute(samples, GroupQuery::analyze);
        };
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION})
    public GroupWindow window(@InfoParam(ParamTag.GOAL) GroupParam param) {
        return new GroupWindow(nearby, param);
    }

    /** EntitySetTracker bootstraps the first partition and maintains stable ids inside this window. */
    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION})
    public static GroupResult analyze(@InfoParam(ParamTag.EVIDENCE) List<NearbyResult> samples) {
        var config = EntitySetTrackingDefaults.trackingParam();
        var tracker = new EntitySetTracker();
        var history = new EntitySetMotionHistory();
        var groups = new ArrayList<GroupView>();
        int missing = 0;
        int unassigned = 0;
        boolean truncated = false;
        for (var sample : samples) {
            missing += sample.getMissingPositions();
            truncated |= sample.isTruncated();
            groups.clear();
            if (sample.getEntities().isEmpty()) {
                // No evidence links a track across an empty frame.
                tracker = new EntitySetTracker();
                history = new EntitySetMotionHistory();
                unassigned = 0;
                continue;
            }
            var snapshots = sample.getEntities().stream().map(NearbyEntityView::getSnapshot).toList();
            var byRef = new HashMap<EntityRef, EntitySnapshot>();
            for (var entity : snapshots) byRef.put(entity.ref(), entity);
            var partition = tracker.update(config, snapshots);
            unassigned = snapshots.size() - partition.getMemberCount();
            for (var group : partition.getSets()) {
                var members = group.members().stream().map(byRef::get).toList();
                var motion = EntitySetMotionAnalyzer.describe(members, group.index(), history, Optional.of(group.profile()));
                groups.add(new GroupView(group, motion));
            }
        }
        return new GroupResult(samples.stream().map(NearbyResult::getSampleTick).toList(),
                List.copyOf(groups), truncated, missing, unassigned);
    }
}
