package mcbot.platform.api.server;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;

/**
 * A read-only opportunity on the server thread after normal work and before the next tick.
 * Valid only within the callback. Check before every bounded read and yield without waiting
 * when time runs out or server work arrives. There may be no window for a tick.
 */
public interface ServerIdleWindow {
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    long tick();

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    boolean hasTime();
}
