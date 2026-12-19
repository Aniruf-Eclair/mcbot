package mcbot.aniruf.perception.scene.domain;

import lombok.Data;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Internal frame used for an individual contact or landmark at its sample tick. */
@Data
public final class SceneObservationFrame {
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sampleTick;
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    private final VecCoords origin;
    @InfoParam(ParamTag.ORIENTATION)
    private final Float yaw;
    @InfoParam(ParamTag.ORIENTATION)
    private final Float pitch;
}
