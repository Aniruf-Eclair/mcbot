package mcbot.platform.api.entity.vision.domain;

import java.util.Map;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.interact.domain.InteractBlockFace;

/** One block, its nearest sampled distance, and a visible point on each face found by sampling. */
@Data
@RequiredArgsConstructor
@AllArgsConstructor
public final class VisionBlockHit {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final BlockRef block;
    @InfoParam(ParamTag.DISTANCE)
    private final Double distance;
    @InfoParam(ParamTag.POSITION)
    private final Map<InteractBlockFace, VecCoords> faces;
    /** Capability of the sampled block state, without reading the block entity. Null if unknown. */
    @InfoParam(ParamTag.STATUS)
    @Setter(AccessLevel.NONE)
    @ToString.Exclude
    private transient Boolean hasBlockEntity;
}
