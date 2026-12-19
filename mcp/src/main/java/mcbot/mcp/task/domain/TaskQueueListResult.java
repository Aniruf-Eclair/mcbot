package mcbot.mcp.task.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
public class TaskQueueListResult implements BasicResult {
    @InfoParam({ParamTag.STATUS, ParamTag.COLLECTION})
    private List<TaskQueueListRow> tasks;
}
