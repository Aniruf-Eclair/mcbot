package mcbot.platform.api.entity.entitySet.domain;

import java.util.List;
import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** One connected cluster of entities within a partition result. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor
public class EntitySet {
    @InfoParam(ParamTag.IDENTITY)
    int index;
    @InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE})
    @NonNull List<EntityRef> members;
    /** Denormalized {@code members.size()} for API consumers and serialization. */
    @InfoParam(ParamTag.QUANTITY)
    int memberCount;
    @InfoParam({ParamTag.EVIDENCE, ParamTag.REFERENCE})
    @NonNull Optional<EntityRef> representative;
    @InfoParam(ParamTag.DETAIL)
    @NonNull EntitySetProfile profile;
}