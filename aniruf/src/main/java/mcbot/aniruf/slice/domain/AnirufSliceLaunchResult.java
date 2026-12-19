package mcbot.aniruf.slice.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Acknowledgement after wiring a slice plan into an {@link mcbot.platform.api.aniruf.AnirufSession}. */
@Data
@EqualsAndHashCode(callSuper = true)
public class AnirufSliceLaunchResult extends AnirufResult {
    @InfoParam(ParamTag.NAME)
    private String planLabel;
    /** Local slice tick span ({@link mcbot.platform.api.aniruf.slice.AnirufSlicePlan#maxEndExclusive()}). */
    @InfoParam(ParamTag.DURATION)
    private Integer durationTicks;
    @InfoParam(ParamTag.STATUS)
    private boolean launched;
}