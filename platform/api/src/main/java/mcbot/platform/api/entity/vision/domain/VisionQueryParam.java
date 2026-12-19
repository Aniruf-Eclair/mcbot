package mcbot.platform.api.entity.vision.domain;

import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.BlockRaySlice;
import mcbot.platform.api.entity.vision.EntityRayBudget;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.constant.VisionLimits;

/**
 * Observer-centric vision query for {@link VisionRead#query}.
 *
 * <p>{@code halfHorizontalFov} / {@code halfVerticalFov}: half-angles in degrees; {@code null} disables
 * that axis filter.
 */
@Data
public class VisionQueryParam implements BasicParam {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull EntityRef observer;
    @InfoParam(ParamTag.ORIENTATION)
    Float yawOverride;
    @InfoParam(ParamTag.ORIENTATION)
    Float pitchOverride;
    @InfoParam(ParamTag.POSITION)
    VecCoords eyeOverride;
    /** Positive distance up to {@link VisionLimits#MAX_RANGE}. */
    @InfoParam({ParamTag.RANGE, ParamTag.CONSTRAINT})
    double maxRange;
    @InfoParam(ParamTag.RANGE)
    Float halfHorizontalFov;
    @InfoParam(ParamTag.RANGE)
    Float halfVerticalFov;
    @InfoParam({ParamTag.VISIBILITY, ParamTag.CONSTRAINT})
    boolean checkLineOfSight;
    /** Optional single-use budget. Check isTruncated() after this read for partial entity coverage. */
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.QUANTITY})
    EntityRayBudget entityRayBudget;
    /** Entity hit limit, zero disables the range query. */
    @InfoParam(ParamTag.CONSTRAINT)
    int maxHits;
    @InfoParam(ParamTag.CONSTRAINT)
    boolean pickRay;
    /** Opt into sampled blocks. Null or zero skips the scan, unless a target is supplied. */
    @InfoParam(ParamTag.CONSTRAINT)
    Integer maxBlockHits;
    /** Optional one-call field budget. Has no effect on a target or crosshair pick. */
    @InfoParam({ParamTag.CONSTRAINT, ParamTag.PROGRESS})
    transient BlockRaySlice blockRaySlice;
    /** Optional single-cell probe instead of a field scan. Must be in the observer dimension. */
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    BlockRef blockTarget;
    @InfoParam(ParamTag.CONSTRAINT)
    VisionMarginParam margin;
    /** Optional tighter bound for opportunistic scans. */
    @InfoParam(ParamTag.CONSTRAINT)
    Integer candidateLimit;
}
