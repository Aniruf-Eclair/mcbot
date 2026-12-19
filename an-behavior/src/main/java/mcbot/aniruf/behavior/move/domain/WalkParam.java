package mcbot.aniruf.behavior.move.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@EqualsAndHashCode(callSuper = true)
public final class WalkParam extends AnirufParam {
    @InfoParam(ParamTag.ORIENTATION)
    private final Double angle;
    @InfoParam(ParamTag.DISTANCE)
    private final Double distance;
}
