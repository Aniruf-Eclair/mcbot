package mcbot.agent.provider.domain;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.ToString;
import mcbot.agent.context.domain.ToolCall;
import mcbot.common.basic.BasicResult;

/** Parsed model response: optional assistant text plus zero or more tool calls. */
@Data
public class ModelTurn implements BasicResult {
    private String text;
    private List<ToolCall> toolCalls = new ArrayList<>();
    private String providerId;
    private String requestId;
    private TokenUsage usage;
    @ToString.Exclude private transient String reasoningContent;
}
