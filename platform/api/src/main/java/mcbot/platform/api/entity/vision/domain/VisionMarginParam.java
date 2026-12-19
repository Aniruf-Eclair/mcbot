package mcbot.platform.api.entity.vision.domain;

import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Optional second band of entity samples from the same broad phase. No additional ray allowance. */
@Data
public final class VisionMarginParam implements BasicParam {
    @InfoParam(ParamTag.RANGE)
    @NonNull private final Float halfHorizontalFov;
    @InfoParam(ParamTag.RANGE)
    @NonNull private final Double nearRadius;
    @InfoParam(ParamTag.CONSTRAINT)
    @NonNull private final Integer limit;
}
