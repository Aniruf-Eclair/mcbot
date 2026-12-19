package mcbot.aniruf.perception.environment.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@EqualsAndHashCode(callSuper = true)
public final class LandscapeParam extends AnirufParam {
    @InfoParam(ParamTag.RANGE)
    private final Double radius;
}
