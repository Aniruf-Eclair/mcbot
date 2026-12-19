package mcbot.mcp.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import mcbot.common.basic.BasicParam;
import org.springframework.lang.Nullable;

/** Optional MCP-side task enqueue hints; mapped to {@code mod/task} by tool code. */
@Data
@Schema(description = "Optional task queue hints for behavior-lane enqueue")
public class TaskSubmitOptions implements BasicParam {
    @Nullable
    @Schema(description = "Added to origin tier for cross-queue arbitration (default 0)")
    private Integer urgency;

    @Nullable
    @Schema(description = "When true, enqueue with queue-internal FIRST priority")
    private Boolean preempt;
}