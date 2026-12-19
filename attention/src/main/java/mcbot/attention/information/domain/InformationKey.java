package mcbot.attention.information.domain;

import java.util.UUID;
import lombok.Data;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Stable within a single binding generation. */
@Data
public final class InformationKey implements BasicParam {
    @InfoParam(ParamTag.DIMENSION)
    private final String dimension;
    @InfoParam(ParamTag.IDENTITY)
    private final UUID identity;
    @InfoParam(ParamTag.CATEGORY)
    private final ParamTag attribute;
    @InfoParam(ParamTag.CATEGORY)
    private final ParamTag role;
}
