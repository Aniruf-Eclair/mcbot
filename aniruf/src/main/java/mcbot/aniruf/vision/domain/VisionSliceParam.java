package mcbot.aniruf.vision.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Per-call ray ceilings. Zero disables that part of the observation. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class VisionSliceParam extends AnirufParam {
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.QUANTITY})
    private final Integer blockRays;
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.QUANTITY})
    private final Integer entityRays;
}
