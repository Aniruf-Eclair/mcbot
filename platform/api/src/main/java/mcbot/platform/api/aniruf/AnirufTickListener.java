package mcbot.platform.api.aniruf;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Per-tick callback after {@link AnirufSession#tick()} has established a bound aniruf.
 * Registered by gameplay modules; invoked only on the platform session thread.
 *
 * @deprecated Prefer {@link mcbot.platform.api.aniruf.driver.AnirufTickDriver} via {@link AnirufSession#setTickDriver}.
 */
@Deprecated
@FunctionalInterface
public interface AnirufTickListener {
    @InfoMethod({MethodTag.SELF, MethodTag.EVENT})
    void onTick(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef aniruf, long worldTimeTicks);
}