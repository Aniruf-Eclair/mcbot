package mcbot.platform.api.entity.entitySet.motion.domain;

import java.util.EnumSet;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/**
 * Special motion analysis for one entity set, separate from core {@link
 * mcbot.platform.api.entity.entitySet.domain.EntitySetProfile}.
 *
 * <p>{@link #notes} may warn that {@code profile.direction} is misleading when {@link
 * EntitySetMotionKind#CYCLIC} or {@link EntitySetMotionKind#OSCILLATING} is present.
 */
@Data
@AllArgsConstructor
public class EntitySetMotionDescriptor implements BasicResult {
    @InfoParam(ParamTag.CATEGORY)
    @NonNull EnumSet<EntitySetMotionKind> kinds;
    @InfoParam(ParamTag.AREA)
    @NonNull EntitySetSpatialFootprint footprint;
    /** Circular-style heading dispersion in [0, 1]; higher means more disagreement. */
    @InfoParam({ParamTag.DIRECTION, ParamTag.DELTA})
    double headingDispersion;
    @InfoParam(ParamTag.DIRECTION)
    @NonNull EntitySetMotionDominantAxis dominantAxis;
    @InfoParam(ParamTag.DETAIL)
    @NonNull String notes;

    public enum EntitySetMotionDominantAxis {
        X,
        Y,
        Z,
        NONE
    }
}