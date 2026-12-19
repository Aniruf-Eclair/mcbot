package mcbot.attention.gaze.domain;

import static mcbot.common.information.enums.ParamTag.*;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;

/** One ranked idle-gaze proposal before mapping to a Motion suggestion. */
@Data
@EqualsAndHashCode(callSuper = true)
@AllArgsConstructor
public final class GazeOffer extends AnirufResult {
    @InfoParam(REFERENCE)
    private Long suggestionId;
    @InfoParam(PRIORITY)
    private Integer score;
    @InfoParam(URGENCY)
    private boolean interruptPause;
    @InfoParam(CATEGORY)
    private boolean sustained;
}