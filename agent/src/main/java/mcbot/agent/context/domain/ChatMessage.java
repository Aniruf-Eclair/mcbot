package mcbot.agent.context.domain;

import java.util.List;
import java.util.Set;
import lombok.Data;
import lombok.ToString;
import mcbot.common.basic.BasicParam;

@Data
public class ChatMessage implements BasicParam {
    private String role;
    private String content;
    private List<ToolCall> toolCalls;
    private String toolCallId;
    private String name;
    private boolean toolError;
    @ToString.Exclude private transient String reasoningContent;
    /** Wire message_id values carried for budget and protection, not sent as a separate field. */
    @ToString.Exclude private transient Set<String> wireEventIds;
    /** Stable in-query tool identity for protection; provider {@link #toolCallId} is execution-only. */
    @ToString.Exclude private transient String runtimeInvocationId;
    /** Must-keep structured observation facts for this message; omitted from Gson transcript serialization. */
    @ToString.Exclude private transient StructuredObservationPack structuredObservation;
}
