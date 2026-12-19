package mcbot.aniruf.motion.scheduler;

import mcbot.aniruf.motion.exception.MotionException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;

/** Fills the server tick's frame with the winning action from each lane. */
public final class AnirufSchedulerTickDriver implements AnirufTickDriver {
    private final AnirufActionScheduler scheduler;

    public AnirufSchedulerTickDriver(AnirufActionScheduler scheduler) {
        this.scheduler = MotionException.required(scheduler, "scheduler");
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    @Override
    public void tick(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime, AnirufTickSink sink) {
        scheduler.apply(sink);
    }
}