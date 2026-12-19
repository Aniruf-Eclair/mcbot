package mcbot.platform.api.world.chunk.domain;

import lombok.Data;
import lombok.NonNull;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Horizontal chunk coordinates in one dimension, not block coordinates. */
@Data
public final class ChunkRef {
    @InfoParam(ParamTag.DIMENSION)
    @NonNull private final String dimensionKey;
    @InfoParam(ParamTag.POSITION)
    @NonNull private final Integer x;
    @InfoParam(ParamTag.POSITION)
    @NonNull private final Integer z;
}
