package mcbot.platform.api.aniruf.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/**
 * Describes one aniruf tick schedule for callers that build configs before {@link
 * mcbot.platform.api.aniruf.AnirufTickScheduler} methods. {@code intervalTicks} is used when
 * {@code recurring}; {@code delayTicks} is the initial wait (also the wait for one-shot).
 */
@Data
public class AnirufTickScheduleParam implements BasicParam {
    /** Gap between recurring firings; must be {@code >= 1} when {@code recurring}. */
    @InfoParam(ParamTag.INTERVAL)
    int intervalTicks;

    /** Ticks after registration before first fire; {@code >= 0}. */
    @InfoParam(ParamTag.DURATION)
    int delayTicks;

    @InfoParam(ParamTag.CONSTRAINT)
    boolean recurring;
}