package mcbot.aniruf.collision.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@EqualsAndHashCode(callSuper = true)
public final class CollisionParam extends AnirufParam {
    /** Exact candidate feet centre. Null keeps the current unrounded bounding box. */
    @InfoParam(ParamTag.POSITION)
    private final VecCoords feet;
    /** Non-negative probe distance below the feet, including zero for direct contact. */
    @InfoParam(ParamTag.RANGE)
    private final Double supportDepth;
}
