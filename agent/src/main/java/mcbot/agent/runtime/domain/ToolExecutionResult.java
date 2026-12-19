package mcbot.agent.runtime.domain;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import mcbot.agent.tool.domain.MovementReceipt;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.common.basic.BasicResult;
import mcbot.common.result.append.domain.ResultAppend;

@Data
@NoArgsConstructor
public final class ToolExecutionResult implements BasicResult {
    private String resolvedName;
    @ToString.Exclude private String text;
    private PublicToolIssue issue;
    private MovementReceipt movement;
    /** Optional presentation from the host for this invocation. Never populated from tool JSON. */
    @ToString.Exclude private transient ResultAppend modelAppend;

    /** Host evidence only. A business refusal may use the same public issue. */
    private transient boolean mcpArgumentRejected;

    public ToolExecutionResult(String resolvedName,
            String text,
            PublicToolIssue issue,
            MovementReceipt movement,
            ResultAppend modelAppend) {
        this.resolvedName = resolvedName;
        this.text = text;
        this.issue = issue;
        this.movement = movement;
        this.modelAppend = modelAppend;
    }

    public ToolExecutionResult(String resolvedName,
            String text,
            PublicToolIssue issue,
            MovementReceipt movement) {
        this(resolvedName, text, issue, movement, null);
    }

    public ToolExecutionResult(String resolvedName,
            String text,
            PublicToolIssue issue) {
        this(resolvedName, text, issue, null);
    }
}
