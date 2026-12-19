package mcbot.platform.api.aniruf.inventory.backpack.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Input for {@link mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess#selectHotbarSlot}. */
@Data
public class AnirufSelectHotbarParam extends AnirufParam {
    /** Hotbar index {@code 0–8}. */
    @InfoParam(ParamTag.IDENTITY)
    int hotbarIndex;
}