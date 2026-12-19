package mcbot.aniruf.hook.breath.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@EqualsAndHashCode(callSuper = true)
public class LowAirParam extends AnirufParam {
    @InfoParam(ParamTag.OXYGEN)
    private Integer airSupply;
    @InfoParam(ParamTag.OXYGEN)
    private Integer maxAirSupply;
}