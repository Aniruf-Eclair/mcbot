package mcbot.platform.api.aniruf.inventory.offhand.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;

/** Off-hand stack snapshot; {@code stack} is {@code null} when empty. */
@Data
public class AnirufReadOffhandResult extends AnirufResult {
    @InfoParam(ParamTag.SUBJECT)
    AnirufItemStackView stack;
}