package mcbot.platform.api.entity.spatial.entitySet;

import java.util.Objects;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.entitySet.EntitySetBootstrap;
import mcbot.platform.api.entity.entitySet.domain.EntitySetPartitionResult;
import mcbot.platform.api.entity.spatial.entitySet.domain.SpatialEntitySetParam;

/**
 * Stateless entity-set partition via {@link EntitySetBootstrap} ({@link
 * mcbot.platform.api.entity.spatial.SpatialClustering}), not {@link
 * mcbot.platform.api.entity.spatial.EntityGroupConnectivity}.
 */
public final class SpatialEntitySets {
    private SpatialEntitySets() {}

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static EntitySetPartitionResult partition(@InfoParam(ParamTag.GOAL) SpatialEntitySetParam param) {
        Objects.requireNonNull(param);
        requireMaxGap(param.getMaxGap());
        return EntitySetBootstrap.bootstrap(param);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static void requireMaxGap(@InfoParam(ParamTag.CONSTRAINT) double maxGap) {
        if (!Double.isFinite(maxGap) || maxGap < 0)
            throw new IllegalArgumentException("maxGap must be finite and >= 0");
    }
}