package mcbot.attention.gaze.domain;

import static mcbot.common.information.enums.InfoFrame.WORLD;
import static mcbot.common.information.enums.InfoUnit.BLOCK;
import static mcbot.common.information.enums.InfoUnit.TICK;
import static mcbot.common.information.enums.ParamTag.*;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.attention.gaze.enums.IdleGazeReturnStyle;
import mcbot.attention.gaze.enums.IdleGazeSector;
import mcbot.attention.gaze.enums.IdleGazeTarget;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.spatial.Vec3d;

/** One bounded offer backed by currently usable evidence. expiresTick is exclusive. */
@Data
@EqualsAndHashCode(callSuper = true)
@AllArgsConstructor
public final class IdleGazeSuggestionResult extends AnirufResult {
    @InfoParam(REFERENCE)
    private Long generation;
    @InfoParam(REFERENCE)
    private Long suggestionId;
    @InfoParam(value = TIMESTAMP, unit = TICK)
    private Long availableTick;
    @InfoParam(value = DEADLINE, unit = TICK)
    private Long expiresTick;
    @InfoParam({TARGET, TYPE})
    private IdleGazeTarget target;
    @InfoParam(value = {POSITION, TARGET}, frame = WORLD, unit = BLOCK)
    private Vec3d hitPos;
    @InfoParam(value = {DIRECTION, TARGET}, frame = WORLD)
    private IdleGazeSector sector;
    @InfoParam(URGENCY)
    private boolean interruptPause;
    @InfoParam(value = DURATION, unit = TICK)
    private Integer dwellTicks;
    @InfoParam(PREFERENCE)
    private IdleGazeReturnStyle returnStyle;
}
