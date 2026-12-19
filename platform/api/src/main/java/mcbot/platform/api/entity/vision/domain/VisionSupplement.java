package mcbot.platform.api.entity.vision.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Optional detached, internal supplement. A missing value means the adapter did not sample the band. */
@Data
public final class VisionSupplement {
    @InfoParam({ParamTag.VELOCITY, ParamTag.SOURCE})
    private VecCoords observerVelocity;
    @InfoParam({ParamTag.STATUS, ParamTag.SOURCE})
    private VisionCombat.Defense observerDefense;
    @InfoParam({ParamTag.COLLECTION, ParamTag.EVIDENCE})
    private List<VisionContact> contacts = List.of();
    @InfoParam(ParamTag.TRUNCATED)
    private boolean partial;
}
