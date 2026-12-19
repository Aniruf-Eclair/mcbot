package mcbot.platform.api.aniruf.attack.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Outcome of {@link mcbot.platform.api.aniruf.attack.AnirufAttackAccess#attackEntity}. */
@Data
public class AnirufAttackEntityResult extends AnirufResult {
    /** {@code true} when an attack was applied to a resolved target. */
    @InfoParam(ParamTag.RESULT)
    boolean hit;
    /** {@code true} when the server declined the action (spectator, missing target, etc.). */
    @InfoParam(ParamTag.STATUS)
    boolean cancelled;
}