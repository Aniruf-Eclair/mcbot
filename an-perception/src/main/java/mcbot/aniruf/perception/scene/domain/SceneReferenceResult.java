package mcbot.aniruf.perception.scene.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.perception.scene.enums.SceneReferenceStatus;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;

/** Internal resolution. Revalidate the block evidence or entity via platform ports on the server thread. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class SceneReferenceResult extends AnirufResult {
    @InfoParam(ParamTag.STATUS)
    private final SceneReferenceStatus status;
    @InfoParam(ParamTag.DIMENSION)
    private final String dimensionKey;
    @InfoParam(ParamTag.EVIDENCE)
    private final SceneObservationFrame frame;
    @InfoParam(ParamTag.POSITION)
    private final VecCoords worldPoint;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final BlockRef block;
    @InfoParam(ParamTag.TYPE)
    private final String blockTypeKey;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final EntityRef entity;
}
