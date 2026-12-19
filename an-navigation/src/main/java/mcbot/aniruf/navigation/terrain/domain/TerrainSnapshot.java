package mcbot.aniruf.navigation.terrain.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;

/** Immutable columns in X-fast order, including a one-block halo. No session or world references. */
@Data
public final class TerrainSnapshot {
    @InfoParam(ParamTag.AREA)
    private final NavigationBounds bounds;
    @InfoParam(ParamTag.LIMITATION)
    private final Sampling sampling;
    @InfoParam(ParamTag.SUBJECT)
    private final Box3d body;
    @InfoParam(ParamTag.AREA)
    private final Box3d border;
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.POSITION})
    private final Coords min;
    @InfoParam(ParamTag.DIRECTION)
    private final Integer side;
    @InfoParam(ParamTag.AREA)
    private final List<TerrainColumn> columns;
}
