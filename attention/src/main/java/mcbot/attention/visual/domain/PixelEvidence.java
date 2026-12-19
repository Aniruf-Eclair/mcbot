package mcbot.attention.visual.domain;

import static mcbot.common.information.enums.ParamTag.*;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;

/** Timestamps in this projection all use the observer's world clock. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class PixelEvidence extends AnirufResult {
    @InfoParam(SUBJECT)
    private final SubjectKey subject;
    @InfoParam(TYPE)
    private final String type;
    @InfoParam({QUANTITY, VISIBILITY})
    private final Integer visiblePixels;
    @InfoParam(THREAT)
    private final Boolean threat;
    @InfoParam({SAMPLE_TICK, THREAT})
    private final Long threatTick;
    @InfoParam(SAMPLE_TICK)
    private final Long frameTick;
    @InfoParam({SAMPLE_TICK, EVIDENCE})
    private final Long observationWorldTick;
}
