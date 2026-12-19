package mcbot.platform.api.aniruf.interact.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Outcome of {@link mcbot.platform.api.aniruf.interact.AnirufInteractAccess#use}. */
@Data
public class AnirufUseResult extends AnirufResult {
    /** {@code true} when the interaction consumed the item (vanilla {@code CONSUME}). */
    @InfoParam(ParamTag.STATUS)
    boolean consumed;
    /** {@code true} when the use succeeded or materially changed state ({@code SUCCESS} / consumes action). */
    @InfoParam(ParamTag.RESULT)
    boolean success;
}