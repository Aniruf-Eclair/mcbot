package mcbot.agent.runtime.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import mcbot.common.basic.BasicParam;

/**
 * Detached environmental trigger for an autonomous agent turn. It never carries a player name or UUID;
 * source adapters keep the evidence references minimal and resolve snapshots when submitting.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QueryTrigger implements BasicParam {
    private String triggerId;
    private String sourceId;
    private String reason;
    private String subject;
    private String taskId;
    private long observedTick;
    private long expiresTick;
    private String evidence;
    private String dimensionKey;
}
