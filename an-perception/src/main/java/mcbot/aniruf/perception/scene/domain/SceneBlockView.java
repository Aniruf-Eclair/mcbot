package mcbot.aniruf.perception.scene.domain;

import lombok.Data;
import mcbot.aniruf.perception.block.domain.BlockView;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;

/** Field and target hits may have different sampling times or angles. Keep their faces separate. */
@Data
public final class SceneBlockView {
    @InfoParam(ParamTag.REFERENCE)
    private final BlockRef ref;
    @InfoParam(ParamTag.EVIDENCE)
    private final BlockView inspection;
    @InfoParam(ParamTag.VISIBILITY)
    private final Visibility visibility;
    @InfoParam(ParamTag.EVIDENCE)
    private final VisionBlockHit fieldHit;
    @InfoParam(ParamTag.EVIDENCE)
    private final VisionBlockHit targetHit;
}
