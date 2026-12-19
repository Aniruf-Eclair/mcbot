package mcbot.platform.api.entity.blockentity.entitySet.domain;

import java.util.List;
import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.blockentity.BlockEntitySnapshot;

/** Input for grouping block entities by connectivity of block centers within {@code maxGap}. */
@Data
public class BlockEntityEntitySetParam implements BasicParam {
    @InfoParam(ParamTag.COLLECTION)
    @NonNull List<BlockEntitySnapshot> snapshots;
    @InfoParam(ParamTag.CONSTRAINT)
    double maxGap;
}