package mcbot.platform.api.entity.simulate.entitySet;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.entitySet.domain.EntitySet;
import mcbot.platform.api.entity.entitySet.domain.EntitySetPartitionResult;
import mcbot.platform.api.entity.entitySet.domain.EntitySetProfile;
import mcbot.platform.api.entity.simulate.entitySet.domain.SimulateEntitySetParam;

/**
 * R0 scaffold for grouping entities before batched {@link mcbot.platform.api.entity.simulate.EntitySimulation}.
 *
 * <p>Returns one singleton {@link EntitySet} per candidate so {@link EntitySet#index()} can serve as a future
 * roll-forward unit id. Attention/condition filtering and spatial merging are deferred until simulate attention
 * lands. Prefer {@link mcbot.platform.api.entity.entitySet.EntitySetTracker} when {@link
 * mcbot.platform.api.entity.EntitySnapshot}s are available.
 */
public final class SimulateEntitySets {
    private static final EntitySetProfile SINGLETON_NEUTRAL =
            new EntitySetProfile(VecCoords.of(0, 0, 0), 0, Optional.empty(), 0);

    private SimulateEntitySets() {}

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static EntitySetPartitionResult partition(@InfoParam(ParamTag.GOAL) SimulateEntitySetParam param) {
        Objects.requireNonNull(param);
        var candidates = param.getCandidates();
        if (candidates.isEmpty()) return new EntitySetPartitionResult(List.of(), 0);
        var sets = new ArrayList<EntitySet>(candidates.size());
        int index = 0;
        for (var ref : candidates) {
            sets.add(new EntitySet(index++, List.of(ref), 1, Optional.of(ref), SINGLETON_NEUTRAL));
        }
        return new EntitySetPartitionResult(List.copyOf(sets), candidates.size());
    }
}