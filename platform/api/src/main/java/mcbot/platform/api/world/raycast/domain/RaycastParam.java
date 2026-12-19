package mcbot.platform.api.world.raycast.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.world.raycast.WorldRaycastRead;

/**
 * Segment or ray in one dimension for {@link WorldRaycastRead#cast}.
 *
 * <p>Specify either {@code to} (inclusive end) or {@code direction} (scaled by {@code maxRange}).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RaycastParam implements BasicParam {
    @InfoParam(ParamTag.DIMENSION)
    @NonNull String dimensionKey;
    @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION})
    @NonNull VecCoords from;
    /** End point when {@code direction} is null. */
    @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION})
    VecCoords to;
    /** Ray direction when {@code to} is null; need not be unit length. */
    @InfoParam(ParamTag.DIRECTION)
    VecCoords direction;
    @InfoParam(ParamTag.CONSTRAINT)
    double maxRange;
    @InfoParam(ParamTag.CONSTRAINT)
    boolean hitBlocks = true;
    @InfoParam(ParamTag.CONSTRAINT)
    boolean hitEntities = true;
    @InfoParam(ParamTag.CONSTRAINT)
    boolean hitFluids = false;
    /** Optional actor for outline shape context and exclusion from entity hits. */
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    EntityRef observer;

    /** Source compatibility for callers using the original all-fields constructor. */
    public RaycastParam(
            @InfoParam(ParamTag.DIMENSION) String dimensionKey,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) VecCoords to,
            @InfoParam(ParamTag.DIRECTION) VecCoords direction,
                        @InfoParam(ParamTag.CONSTRAINT)
                        double maxRange,
                                @InfoParam(ParamTag.CONSTRAINT) boolean hitBlocks,
                                @InfoParam(ParamTag.CONSTRAINT) boolean hitEntities,
                                @InfoParam(ParamTag.CONSTRAINT) boolean hitFluids) {
        this(dimensionKey, from, to, direction, maxRange, hitBlocks, hitEntities, hitFluids, null);
    }
}