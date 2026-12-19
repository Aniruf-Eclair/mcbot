package mcbot.platform.api.aniruf.activity.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

@Data
public class AnirufDigActivityParam extends AnirufParam {
    @InfoParam(ParamTag.IDENTITY)
    private long requestId;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private BlockRef block;
    /** Forge block face name; {@code null} defaults at execution. */
    @InfoParam(ParamTag.DIRECTION)
    private String face;
}