package mcbot.aniruf.perception.scene.domain;

import lombok.Data;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;

/** Nearby means positive spatial evidence, including drops and the final group sample. */
@Data
public final class SceneEntityView {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final EntityRef entity;
    @InfoParam(ParamTag.STATUS)
    private final boolean nearby;
    @InfoParam(ParamTag.STATUS)
    private final boolean droppedItem;
    @InfoParam(ParamTag.VISIBILITY)
    private final Visibility visibility;
    @InfoParam({ParamTag.VISIBILITY, ParamTag.EVIDENCE})
    private final VisionEntityHit hit;
}
