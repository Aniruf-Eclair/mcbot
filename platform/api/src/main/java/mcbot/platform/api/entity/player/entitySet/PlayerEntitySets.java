package mcbot.platform.api.entity.player.entitySet;

import java.util.ArrayList;
import java.util.Objects;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.domain.EntitySetPartitionResult;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.entitySet.domain.PlayerEntitySetParam;
import mcbot.platform.api.entity.spatial.entitySet.SpatialEntitySets;
import mcbot.platform.api.entity.spatial.entitySet.domain.SpatialEntitySetParam;

/**
 * Partitions {@link mcbot.platform.api.entity.player.PlayerRef} bodies into spatial entity sets.
 *
 * <p>Offline players ({@link PlayerRead#online} returns {@code false}) are omitted from the partition.
 */
public final class PlayerEntitySets {
    private PlayerEntitySets() {}

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static EntitySetPartitionResult partition(
            @InfoParam(ParamTag.GOAL) PlayerEntitySetParam param, PlayerRead read) {
        Objects.requireNonNull(param);
        Objects.requireNonNull(read);
        SpatialEntitySets.requireMaxGap(param.getMaxGap());
        var snapshots = new ArrayList<EntitySnapshot>();
        for (var player : param.getPlayers()) {
            if (!read.online(player)) continue;
            snapshots.add(read.read(player));
        }
        return SpatialEntitySets.partition(new SpatialEntitySetParam(snapshots, param.getMaxGap()));
    }
}