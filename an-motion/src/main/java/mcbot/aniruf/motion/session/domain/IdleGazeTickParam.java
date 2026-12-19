package mcbot.aniruf.motion.session.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** The binding's current server tick and optional suggestion. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class IdleGazeTickParam extends AnirufParam {
    @InfoParam(ParamTag.IDENTITY)
    private Long generation;
    @InfoParam({ParamTag.CURRENT, ParamTag.SAMPLE_TICK})
    private Long serverTick;
    @InfoParam(ParamTag.GOAL)
    private IdleGazeSuggestionParam suggestion;
}
