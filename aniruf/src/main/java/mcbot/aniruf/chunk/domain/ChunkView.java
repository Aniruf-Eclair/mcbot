package mcbot.aniruf.chunk.domain;

import lombok.Data;
import lombok.NonNull;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;

/** Current binding, exact eye position, angles in degrees and server view distance in chunks. */
@Data
public final class ChunkView {
    @InfoParam(ParamTag.REFERENCE)
    @NonNull private final AnirufRef binding;
    @InfoParam(ParamTag.POSITION)
    @NonNull private final VecCoords eye;
    @InfoParam(ParamTag.ORIENTATION)
    @NonNull private final Float yaw;
    @InfoParam(ParamTag.ORIENTATION)
    @NonNull private final Float pitch;
    @InfoParam(ParamTag.DISTANCE)
    @NonNull private final Integer viewDistance;
}
