package mcbot.platform.api.aniruf.entitySet;

import java.util.ArrayList;
import java.util.Objects;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.aniruf.entitySet.domain.AnirufEntitySetParam;
import mcbot.platform.api.entity.entitySet.domain.EntitySetPartitionResult;
import mcbot.platform.api.entity.spatial.entitySet.SpatialEntitySets;
import mcbot.platform.api.entity.spatial.entitySet.domain.SpatialEntitySetParam;

/** Partitions aniruf-controlled bodies using the shared spatial connectivity path. */
public final class AnirufEntitySets {
    private AnirufEntitySets() {}

    @InfoMethod({MethodTag.SELF, MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static EntitySetPartitionResult partition(
            @InfoParam(ParamTag.GOAL) AnirufEntitySetParam param, EntityRead read) {
        Objects.requireNonNull(param);
        Objects.requireNonNull(read);
        SpatialEntitySets.requireMaxGap(param.getMaxGap());
        var snapshots = new ArrayList<EntitySnapshot>();
        for (var aniruf : param.getAnirufs()) snapshots.add(read.read(aniruf.entity()));
        return SpatialEntitySets.partition(new SpatialEntitySetParam(snapshots, param.getMaxGap()));
    }
}