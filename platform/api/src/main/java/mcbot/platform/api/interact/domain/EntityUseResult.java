package mcbot.platform.api.interact.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Outcome of {@link mcbot.platform.api.interact.EntityInteractAccess#use}. */
@Data
public class EntityUseResult {
    /** {@code true} when the interaction consumed the item (vanilla {@code CONSUME}). */
    @InfoParam(ParamTag.STATUS)
    boolean consumed;
    /** {@code true} when the use succeeded or materially changed state ({@code SUCCESS} / consumes action). */
    @InfoParam(ParamTag.RESULT)
    boolean success;
}