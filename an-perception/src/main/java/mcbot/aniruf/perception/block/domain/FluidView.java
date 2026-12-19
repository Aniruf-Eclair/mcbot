package mcbot.aniruf.perception.block.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
public final class FluidView {
    @InfoParam(ParamTag.TYPE)
    private final String typeKey;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer amount;
    @InfoParam(ParamTag.SOURCE)
    private final boolean source;
}
