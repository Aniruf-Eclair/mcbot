package mcbot.platform.api.block;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Loader-neutral handle to a world block cell (block state at a fixed position). */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class BlockRef {
    @InfoParam(ParamTag.DIMENSION)
    @NonNull String dimensionKey;
    @InfoParam(ParamTag.POSITION)
    @NonNull Coords block;
}