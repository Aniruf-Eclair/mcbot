package mcbot.platform.api.block.domain;

import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Detached block facts. Light is the raw level in each layer, before time-of-day adjustment. */
@Data
@AllArgsConstructor
public class BlockDetailView {
    /** State property names and their serialized values, including modded properties. */
    @InfoParam(ParamTag.DETAIL)
    private Map<String, String> properties;
    /** Sorted registry tag identifiers, without the command syntax prefix. */
    @InfoParam(ParamTag.COLLECTION)
    private List<String> tags;
    /** Null for dry cells. Waterlogged blocks retain both their block identity and their fluid. */
    @InfoParam(ParamTag.SUBJECT)
    private BlockFluidView fluid;
    /** Native destroy speed, including negative values for unbreakable blocks. */
    @InfoParam(ParamTag.STATUS)
    private Float hardness;
    @InfoParam(ParamTag.STATUS)
    private Integer skyLight;
    @InfoParam(ParamTag.STATUS)
    private Integer blockLight;
}
