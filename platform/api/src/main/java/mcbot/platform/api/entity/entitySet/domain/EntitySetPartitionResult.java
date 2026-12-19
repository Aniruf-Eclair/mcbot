package mcbot.platform.api.entity.entitySet.domain;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Partition of entity refs into spatially connected sets (or submodule-specific grouping). */
@Data
@AllArgsConstructor
public class EntitySetPartitionResult implements BasicResult {
    @InfoParam(ParamTag.COLLECTION)
    @NonNull List<EntitySet> sets;
    @InfoParam(ParamTag.QUANTITY)
    int memberCount;
}