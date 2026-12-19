package mcbot.task.spec;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.task.TaskException;

/** IDs are stable within a queue. A new run number is issued on every dispatch. */
public record TaskSnapshot(
        @InfoParam(ParamTag.IDENTITY) Long id,
        @InfoParam(ParamTag.CONSTRAINT) TaskSpec spec,
        @InfoParam(ParamTag.STATUS) TaskStatus status,
        @InfoParam(ParamTag.PROGRESS) Integer completed,
        @InfoParam(ParamTag.IDENTITY) Long run) {
    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    public Integer remaining() { return status == TaskStatus.COMPLETED ? 0 : TaskException.total(spec) - completed; }
}