package mcbot.attention.visual.encoding.domain;

import static mcbot.common.information.enums.ParamTag.*;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;

/** Identity and position in one detached image. Centre is relative to the observer's eye. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class VisualTarget extends AnirufResult {
    @InfoParam(REFERENCE)
    private final Integer number;
    @InfoParam(POSITION)
    private final Integer x;
    @InfoParam(POSITION)
    private final Integer y;
    @InfoParam(THREAT)
    private final Boolean threat;
    @InfoParam(TYPE)
    private final String chineseType;
    @InfoParam(POSITION)
    private final VecCoords center;
    @InfoParam(VELOCITY)
    private final VecCoords velocity;
}
