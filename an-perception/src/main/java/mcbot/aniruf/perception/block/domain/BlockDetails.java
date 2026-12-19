package mcbot.aniruf.perception.block.domain;

import java.util.List;
import java.util.Map;
import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** A null fluid in a known inspection means a dry cell. Light levels are raw layer values. */
@Data
public final class BlockDetails {
    @InfoParam(ParamTag.DETAIL)
    private final Map<String, String> properties;
    @InfoParam(ParamTag.COLLECTION)
    private final List<String> tags;
    @InfoParam(ParamTag.SUBJECT)
    private final FluidView fluid;
    @InfoParam(ParamTag.STATUS)
    private final Float hardness;
    @InfoParam(ParamTag.STATUS)
    private final Integer skyLight;
    @InfoParam(ParamTag.STATUS)
    private final Integer blockLight;
}
