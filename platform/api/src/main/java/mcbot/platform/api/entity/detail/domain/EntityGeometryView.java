package mcbot.platform.api.entity.detail.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;

/** Current entity dimensions in blocks. Bounds preserve the exact coordinates of the live box. */
@Data
public final class EntityGeometryView {
    /** Lowercase pose name, e.g. "standing" or "crouching". */
    @InfoParam(ParamTag.STATUS)
    private final String pose;
    @InfoParam(ParamTag.DISTANCE)
    private final Float width;
    @InfoParam(ParamTag.DISTANCE)
    private final Float height;
    /** Eye height relative to the entity origin. */
    @InfoParam(ParamTag.RANGE)
    private final Float eyeHeight;
    @InfoParam(ParamTag.AREA)
    private final Box3d bounds;
}
