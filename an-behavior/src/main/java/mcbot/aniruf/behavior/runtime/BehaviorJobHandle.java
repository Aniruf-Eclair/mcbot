package mcbot.aniruf.behavior.runtime;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;

/** Active completion hook for opportunistic jobs that finish outside the tick scheduler. */
public interface BehaviorJobHandle {
    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    void succeed();

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    void fail();
}