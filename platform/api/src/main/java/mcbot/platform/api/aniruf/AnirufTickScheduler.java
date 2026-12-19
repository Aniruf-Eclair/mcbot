package mcbot.platform.api.aniruf;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Registers recurring or one-shot work on the bound aniruf server tick thread. Implemented by the
 * platform build; tasks run only while {@link AnirufSession} has a live bound body.
 *
 * <p>Order within {@link AnirufSession#tick()}: due scheduled callbacks run first, then the session
 * {@link mcbot.platform.api.aniruf.driver.AnirufTickDriver} fills an {@link
 * mcbot.platform.api.aniruf.frame.AnirufActionFrame} for commit. Callbacks must finish quickly; do not
 * block the server tick thread.
 */
public interface AnirufTickScheduler {
    /**
     * Fires {@code callback} every {@code intervalTicks} server ticks (first fire after
     * {@code intervalTicks} from registration). {@code intervalTicks} must be {@code >= 1}.
     */
    @InfoMethod({MethodTag.SELF, MethodTag.INTENTION})
    AnirufTickHandle scheduleEvery(@InfoParam(ParamTag.INTERVAL) int intervalTicks, AnirufScheduledTick callback);

    /**
     * Fires {@code callback} once after {@code delayTicks} server ticks. {@code delayTicks} must be
     * {@code >= 0} ({@code 0} may run on the same {@link AnirufSession#tick()} if registered earlier
     * in that tick).
     */
    @InfoMethod({MethodTag.SELF, MethodTag.INTENTION})
    AnirufTickHandle scheduleOnce(@InfoParam(ParamTag.DURATION) int delayTicks, AnirufScheduledTick callback);

    @InfoMethod({MethodTag.SELF, MethodTag.ASSESSMENT})
    void cancel(AnirufTickHandle handle);

    /** Cancels every pending schedule for this session. */
    @InfoMethod({MethodTag.SELF, MethodTag.ASSESSMENT})
    void cancelAll();
}