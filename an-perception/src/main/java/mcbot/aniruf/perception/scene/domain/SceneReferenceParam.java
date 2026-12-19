package mcbot.aniruf.perception.scene.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;

@Data
@EqualsAndHashCode(callSuper = true)
public final class SceneReferenceParam extends AnirufParam {
    @InfoParam(ParamTag.REFERENCE)
    private final String referenceId;
    @InfoParam(ParamTag.REFERENCE)
    private final AnirufRef binding;
    /** Same server tick clock used by AnirufQueryQueue.tick. */
    @InfoParam(ParamTag.TIMESTAMP)
    private final Long serverTick;
}
