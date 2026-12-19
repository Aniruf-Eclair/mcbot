package mcbot.platform.api.aniruf.attack.domain;

import lombok.Data;
import lombok.NonNull;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** Input for {@link mcbot.platform.api.aniruf.attack.AnirufAttackAccess#attackEntity}. */
@Data
public class AnirufAttackEntityParam extends AnirufParam {
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    @NonNull EntityRef target;
    /** {@code true} for main hand (vanilla default attack uses main hand). */
    @InfoParam(ParamTag.STATUS)
    boolean mainHand;
}