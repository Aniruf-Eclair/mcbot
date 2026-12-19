package mcbot.aniruf.motion.session.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.aniruf.motion.session.enums.IdleGazeFeedbackStage;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/**
 * Idle gaze progress after the pulse commit. A turn reports its initial and requested angles.
 * Arrival and completion can also carry the sampled pose that confirmed the turn.
 */
@Data
@EqualsAndHashCode(callSuper = true)
public final class IdleGazeFeedbackResult extends AnirufResult {
    @InfoParam(ParamTag.IDENTITY)
    private Long generation;
    @InfoParam(ParamTag.DIMENSION)
    private String dimension;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private Long serverTick;
    /** Suggestion ID for a suggested gaze, or the motion session's independent ID for a fallback gaze. */
    @InfoParam(ParamTag.IDENTITY)
    private Long gazeId;
    @InfoParam(ParamTag.SOURCE)
    private boolean suggested;
    @InfoParam(ParamTag.PROGRESS)
    private IdleGazeFeedbackStage stage;
    @InfoParam({ParamTag.ORIENTATION, ParamTag.YAW, ParamTag.ORIGIN})
    private Float fromYaw;
    @InfoParam({ParamTag.ORIENTATION, ParamTag.PITCH, ParamTag.ORIGIN})
    private Float fromPitch;
    @InfoParam({ParamTag.ORIENTATION, ParamTag.YAW, ParamTag.EXPECTED})
    private Float expectedYaw;
    @InfoParam({ParamTag.ORIENTATION, ParamTag.PITCH, ParamTag.EXPECTED})
    private Float expectedPitch;
    @InfoParam({ParamTag.ORIENTATION, ParamTag.YAW, ParamTag.CURRENT})
    private Float observedYaw;
    @InfoParam({ParamTag.ORIENTATION, ParamTag.PITCH, ParamTag.CURRENT})
    private Float observedPitch;
}
