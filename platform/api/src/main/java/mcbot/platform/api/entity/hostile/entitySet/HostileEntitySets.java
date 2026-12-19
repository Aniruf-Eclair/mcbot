package mcbot.platform.api.entity.hostile.entitySet;

import java.util.ArrayList;
import java.util.Objects;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.domain.EntitySetPartitionResult;
import mcbot.platform.api.entity.hostile.HostileEntityCatalog;
import mcbot.platform.api.entity.hostile.entitySet.domain.HostileEntitySetParam;
import mcbot.platform.api.entity.spatial.entitySet.SpatialEntitySets;
import mcbot.platform.api.entity.spatial.entitySet.domain.SpatialEntitySetParam;

/** Partitions dynamic hostile catalog entries into spatially connected {@link mcbot.platform.api.entity.entitySet.domain.EntitySet}s. */
public final class HostileEntitySets {
    private HostileEntitySets() {}

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static EntitySetPartitionResult partition(
            @InfoParam(ParamTag.GOAL) HostileEntitySetParam param, HostileEntityCatalog catalog, EntityRead read) {
        Objects.requireNonNull(param);
        Objects.requireNonNull(catalog);
        Objects.requireNonNull(read);
        SpatialEntitySets.requireMaxGap(param.getMaxGap());
        var snapshots = new ArrayList<EntitySnapshot>();
        for (var ref : catalog.hostileTo(param.getPlayer())) snapshots.add(read.read(ref));
        return SpatialEntitySets.partition(new SpatialEntitySetParam(snapshots, param.getMaxGap()));
    }
}