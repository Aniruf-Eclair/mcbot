package mcbot.platform.api.world.terrain.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NonNull;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.terrain.constant.TerrainLimits;

/** Inclusive block corners. Volume must be at most {@link TerrainLimits#MAX_CELLS}. */
@Data
@EqualsAndHashCode(callSuper = true)
public class TerrainQueryParam extends AnirufParam {
    @InfoParam(ParamTag.DIMENSION)
    @NonNull private String dimensionKey;
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.POSITION})
    @NonNull private Coords min;
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.POSITION})
    @NonNull private Coords max;
}
