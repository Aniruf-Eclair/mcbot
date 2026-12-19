package mcbot.aniruf.interact.domain;

import java.util.Optional;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseResult;

/** Outcome of {@link mcbot.aniruf.interact.AnirufGazeThenUse} block orchestration. */
@Data
@EqualsAndHashCode(callSuper = false)
public class AnirufGazeUseResult extends AnirufParam {
    /** {@code true} when center-ray LOS pick hit the requested block. */
    @InfoParam(ParamTag.STATUS)
    private boolean aimed;

    /** {@code true} when {@link mcbot.platform.api.aniruf.interact.AnirufInteractAccess#use} was invoked. */
    @InfoParam(ParamTag.STATUS)
    private boolean used;

    /** Present when {@link #used} is {@code true}. */
    @InfoParam(ParamTag.RESULT)
    private Optional<AnirufUseResult> useResult = Optional.empty();
}