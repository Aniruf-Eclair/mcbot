package mcbot.platform.api.aniruf.inventory.backpack.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Outcome of {@link mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess#selectHotbarSlot}. */
@Data
public class AnirufSelectHotbarResult extends AnirufResult {
    @InfoParam({ParamTag.IDENTITY, ParamTag.PREVIOUS})
    int previousHotbarIndex;
    @InfoParam(ParamTag.IDENTITY)
    int selectedHotbarIndex;
    @InfoParam(ParamTag.RESULT)
    boolean applied;
}