package mcbot.platform.api.block.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Native fluid id, amount and source flag, including flowing variants. */
@Data
@AllArgsConstructor
public class BlockFluidView {
    @InfoParam(ParamTag.TYPE)
    private String typeKey;
    @InfoParam(ParamTag.QUANTITY)
    private Integer amount;
    @InfoParam(ParamTag.SOURCE)
    private boolean source;
}
