package mcbot.platform.api.entity.spatial.entitySet.domain;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.constant.EntitySetTrackingDefaults;

/**
 * Input for spatial clustering partition of detached entity snapshots.
 *
 * <p>R0 uses {@link mcbot.platform.api.entity.spatial.SpatialClustering} via {@link
 * mcbot.platform.api.entity.entitySet.EntitySetBootstrap}. {@code maxGap} is retained for submodule params:
 * when {@code minGroupGap} is unset and {@code maxGap > 0}, it overrides {@link EntitySetTrackingDefaults#MIN_GROUP_GAP}.
 */
@Data
@AllArgsConstructor
public class SpatialEntitySetParam implements BasicParam {
    @InfoParam(ParamTag.SUBJECT)
    @NonNull List<EntitySnapshot> snapshots;
    @InfoParam(ParamTag.CONSTRAINT)
    double maxGap;
    @InfoParam(ParamTag.CONSTRAINT)
    Integer maxPointsPerGroup;
    @InfoParam(ParamTag.CONSTRAINT)
    Double minGroupGap;
    @InfoParam(ParamTag.CONSTRAINT)
    Double minGroupGain;
    @InfoParam(ParamTag.CONSTRAINT)
    Double minPointGain;
    @InfoParam(ParamTag.DIRECTION)
    Double velocityMinForDirection;

    public SpatialEntitySetParam(@InfoParam(ParamTag.SUBJECT) @NonNull List<EntitySnapshot> snapshots,
            @InfoParam(ParamTag.CONSTRAINT) double maxGap) {
        this(snapshots, maxGap, null, null, null, null, null);
    }
}