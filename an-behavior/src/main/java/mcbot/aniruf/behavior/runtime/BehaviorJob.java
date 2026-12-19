package mcbot.aniruf.behavior.runtime;

import mcbot.aniruf.behavior.runtime.domain.BehaviorTickParam;
import mcbot.aniruf.behavior.runtime.enums.BehaviorTickStatus;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Lifecycle callbacks for one behavior task submitted to {@link BehaviorRuntime}. */
public interface BehaviorJob {
    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    BehaviorTickStatus tick(@InfoParam(ParamTag.EVIDENCE) BehaviorTickParam context,
            @InfoParam(ParamTag.TARGET) AnirufActionScheduler actions);

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    default void afterArbitration(@InfoParam(ParamTag.EVIDENCE) BehaviorTickParam context) {}

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    default long lastProgressTick() { return 0L; }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    default void onYielded() {}

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    default void onSuperseded() {}

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    default void onControlLost() {}

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    default void onTimeout() {}

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    default void onCancelled() {}

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    default void onUnbound() {}

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    default void onBindingChanged() {}

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    default void onClosed() {}

    /** Invoked after the behavior queue records {@link BehaviorTickStatus#SUCCEEDED}. */
    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    default void afterQueueSuccess() {}

    /** Invoked after the behavior queue records {@link BehaviorTickStatus#BLOCKED}. */
    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    default void afterQueueBlocked() {}
}