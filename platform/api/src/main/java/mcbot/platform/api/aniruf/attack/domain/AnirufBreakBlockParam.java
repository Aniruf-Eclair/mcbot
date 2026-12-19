package mcbot.platform.api.aniruf.attack.domain;

import lombok.Data;
import lombok.NonNull;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

/** Input for one destroy step toward a block cell. */
@Data
public class AnirufBreakBlockParam extends AnirufParam {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull BlockRef block;
    /** Block face for vanilla destroy packets; {@code null} defaults at execution (e.g. UP). */
    @InfoParam(ParamTag.DIRECTION)
    String face;
}