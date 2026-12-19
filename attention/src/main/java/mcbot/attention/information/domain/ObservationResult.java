package mcbot.attention.information.domain;

import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.attention.algorithm.domain.SampleState;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

@Data
@EqualsAndHashCode(callSuper = true)
public final class ObservationResult extends AnirufResult {
    @InfoParam(ParamTag.STATUS)
    private final boolean accepted;
    /** Scalars observed in this call, including individual angles. Empty on rejection. */
    @InfoParam(ParamTag.EVIDENCE)
    private final Map<InformationKey, SampleState<Double>> values;
    /** World positions and velocities observed in this call. Empty on rejection. */
    @InfoParam(ParamTag.EVIDENCE)
    private final Map<InformationKey, SampleState<Vec3d>> vectors;
}
