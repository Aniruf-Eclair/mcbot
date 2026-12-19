package mcbot.platform.api.entity.blockentity;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Minimal block-entity sampling row. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class BlockEntitySnapshot {
    @InfoParam(ParamTag.REFERENCE)
    @NonNull BlockEntityRef ref;
    @InfoParam(ParamTag.TYPE)
    @NonNull String typeKey;
    @InfoParam(ParamTag.STATUS)
    boolean present;
}