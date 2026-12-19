package mcbot.aniruf.query;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Optional session-level sampling after active requests have had their idle slices. */
public interface QueryPrefetch {
    @InfoMethod(MethodTag.OBSERVATION)
    void prefetch(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame);

    /** Drop all observations on unbind, replacement (including the same UUID), or shutdown. */
    void reset();
}
