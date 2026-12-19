package mcbot.platform.api.entity.blockentity;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Loader-neutral handle to a block entity at a fixed block position (no UUID). */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class BlockEntityRef {
    @InfoParam(ParamTag.DIMENSION)
    @NonNull String dimensionKey;
    @InfoParam(ParamTag.POSITION)
    @NonNull Coords block;
}