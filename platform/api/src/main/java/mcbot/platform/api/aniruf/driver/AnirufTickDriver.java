package mcbot.platform.api.aniruf.driver;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;

/**
 * Produces per-tick contributions into {@link AnirufTickSink} before the platform commits them.
 * Installed on {@link mcbot.platform.api.aniruf.AnirufSession} via {@link
 * mcbot.platform.api.aniruf.AnirufSession#setTickDriver}.
 */
public interface AnirufTickDriver {

    /**
     * Fill {@code sink} for this server tick. Definitions are side-effect-free until the platform
     * session commit runs.
     */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void tick(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime, AnirufTickSink sink);

    /** {@code true} when this driver no longer needs ticks (e.g. slice past end). */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    default boolean isFinished() {
        return false;
    }
}