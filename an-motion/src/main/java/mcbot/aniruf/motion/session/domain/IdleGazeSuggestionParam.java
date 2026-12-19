package mcbot.aniruf.motion.session.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.aniruf.motion.session.enums.IdleGazeReturnStyle;
import mcbot.aniruf.motion.session.enums.IdleGazeSector;
import mcbot.aniruf.motion.session.enums.IdleGazeTarget;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** A single proposed idle glance, valid for [availableTick, expiresTick) in one binding generation. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class IdleGazeSuggestionParam extends AnirufParam {
    @InfoParam(ParamTag.IDENTITY)
    private Long generation;
    @InfoParam(ParamTag.IDENTITY)
    private Long suggestionId;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private Long availableTick;
    @InfoParam(ParamTag.DEADLINE)
    private Long expiresTick;
    @InfoParam({ParamTag.TARGET, ParamTag.TYPE})
    private IdleGazeTarget target;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private VecCoords hitPos;
    @InfoParam({ParamTag.TARGET, ParamTag.DIRECTION})
    private IdleGazeSector sector;
    @InfoParam(ParamTag.URGENCY)
    private boolean interruptPause;
    @InfoParam(ParamTag.DURATION)
    private Integer dwellTicks;
    @InfoParam(ParamTag.PREFERENCE)
    private IdleGazeReturnStyle returnStyle;
}
