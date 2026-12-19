package mcbot.platform.api.aniruf.inventory.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Loader-neutral item stack snapshot (registry id string, not MC {@code ItemStack}). */
@Data
public class AnirufItemStackView {
    /** Registry id, e.g. {@code minecraft:diamond_pickaxe}. */
    @InfoParam(ParamTag.TYPE)
    String itemId;
    @InfoParam(ParamTag.QUANTITY)
    int count;
    /** Extra item data is present. Do not consume such a stack as ordinary building material. */
    @InfoParam(ParamTag.STATUS)
    boolean tagged;
    /** Remaining durability when damageable; {@code null} when not applicable. */
    @InfoParam(ParamTag.DURABILITY)
    Integer durabilityRemaining;
}