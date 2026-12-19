package mcbot.aniruf.ui.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Item origin in logical screen pixels, indexed by the companion's backpack, not the menu. */
@Data
public final class AnirufSlotView implements BasicResult {
    @InfoParam(ParamTag.IDENTITY)
    private final Integer inventoryIndex;
    @InfoParam(ParamTag.POSITION)
    private final Integer x;
    @InfoParam(ParamTag.POSITION)
    private final Integer y;
}
