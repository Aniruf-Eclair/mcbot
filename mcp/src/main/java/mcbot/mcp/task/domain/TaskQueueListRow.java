package mcbot.mcp.task.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.task.scheduler.TaskOrigin;
import mcbot.task.spec.TaskStatus;

/** Protocol row copied from {@code TaskQueue.View}. The task spec stays in the scheduler. */
@Data
public class TaskQueueListRow implements BasicResult {
    @InfoParam(ParamTag.SOURCE)
    private TaskOrigin origin;
    @InfoParam(ParamTag.IDENTITY)
    private Long id;
    @InfoParam(ParamTag.IDENTITY)
    private Long run;
    @InfoParam(ParamTag.STATUS)
    private TaskStatus status;
    @InfoParam(ParamTag.PROGRESS)
    private Integer completed;
    @InfoParam(ParamTag.PROGRESS)
    private Integer remaining;
    @InfoParam(ParamTag.CONSTRAINT)
    private List<String> resources;
}
