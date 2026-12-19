package mcbot.platform.api.aniruf.inventory.mainhand.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;

/** Main-hand stack snapshot; {@code stack} is {@code null} when empty. */
@Data
public class AnirufReadMainHandResult extends AnirufResult {
    /** Hotbar slot index backing main hand ({@code 0–8}). */
    @InfoParam(ParamTag.IDENTITY)
    int hotbarSlotIndex;
    @InfoParam(ParamTag.SUBJECT)
    AnirufItemStackView stack;
}