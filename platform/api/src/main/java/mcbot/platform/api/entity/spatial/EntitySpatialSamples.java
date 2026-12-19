package mcbot.platform.api.entity.spatial;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntitySnapshot;

/** Maps neutral {@link EntitySnapshot} rows to {@link SpatialClustering.Sample} for grouping algorithms. */
public final class EntitySpatialSamples {
    private EntitySpatialSamples() {}

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static SpatialClustering.Sample fromSnapshot(
            @InfoParam(ParamTag.EVIDENCE) EntitySnapshot snapshot, int partition) {
        var position = snapshot.placement().position();
        return new SpatialClustering.Sample(
                snapshot.ref().uuid().toString(),
                position.x(),
                position.y(),
                position.z(),
                partition);
    }
}