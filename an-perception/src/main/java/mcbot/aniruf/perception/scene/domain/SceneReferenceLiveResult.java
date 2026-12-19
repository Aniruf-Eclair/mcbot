package mcbot.aniruf.perception.scene.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.perception.scene.enums.SceneReferenceLiveStatus;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;

/** Live revalidation of a stored scene reference on the server thread. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class SceneReferenceLiveResult extends AnirufResult {
    @InfoParam(ParamTag.STATUS)
    private final SceneReferenceLiveStatus status;
    @InfoParam(ParamTag.DIMENSION)
    private final String dimensionKey;
    @InfoParam(ParamTag.EVIDENCE)
    private final SceneObservationFrame frame;
    @InfoParam(ParamTag.POSITION)
    private final VecCoords livePoint;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final BlockRef block;
    @InfoParam(ParamTag.TYPE)
    private final String blockTypeKey;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final EntityRef entity;
}