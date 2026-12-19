package mcbot.platform.api.entity.blockentity.entitySet.domain;

import java.util.List;
import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.blockentity.BlockEntityRef;

/** One connected cluster of block entities within a partition result. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor
public class BlockEntitySet {
    @InfoParam(ParamTag.IDENTITY)
    int index;
    @InfoParam(ParamTag.PARTICIPANT)
    @NonNull List<BlockEntityRef> members;
    @InfoParam(ParamTag.EVIDENCE)
    @NonNull Optional<BlockEntityRef> representative;
}