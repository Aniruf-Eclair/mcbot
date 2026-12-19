package mcbot.platform.api.world.collision.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NonNull;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.world.terrain.constant.TerrainLimits;

/** Positive-volume world box. The box plus the downward probe may span up to {@link TerrainLimits#MAX_CELLS} cells. */
@Data
@EqualsAndHashCode(callSuper = true)
public class CollisionQueryParam extends AnirufParam {
    @InfoParam(ParamTag.DIMENSION)
    @NonNull private String dimensionKey;
    @InfoParam(ParamTag.AREA)
    @NonNull private Box3d box;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private EntityRef actor;
    /** Non-negative distance below minY. Defaults to checking direct contact only. */
    @InfoParam(ParamTag.RANGE)
    private Double supportDepth = 0.0;
}
