package mcbot.platform.api.entity.blockentity.entitySet.domain;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Partition of block-entity refs into spatially connected sets on the block grid. */
@Data
@AllArgsConstructor
public class BlockEntitySetPartitionResult implements BasicResult {
    @InfoParam(ParamTag.COLLECTION)
    @NonNull List<BlockEntitySet> sets;
    @InfoParam(ParamTag.QUANTITY)
    int memberCount;
}