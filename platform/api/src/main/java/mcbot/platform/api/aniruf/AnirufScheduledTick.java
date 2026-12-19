package mcbot.platform.api.aniruf;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Callback invoked by {@link AnirufTickScheduler} when a scheduled tick is due. Same shape as
 * {@link AnirufTickListener#onTick(AnirufRef, long)}; must return quickly and run only on the aniruf
 * server tick thread.
 */
@FunctionalInterface
public interface AnirufScheduledTick {
    @InfoMethod({MethodTag.SELF, MethodTag.EVENT})
    void onTick(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef aniruf, long worldTimeTicks);
}