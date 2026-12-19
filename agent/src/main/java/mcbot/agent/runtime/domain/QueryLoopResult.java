package mcbot.agent.runtime.domain;

import java.util.List;
import lombok.Data;
import mcbot.agent.runtime.enums.PublicChatControl;
import mcbot.agent.runtime.enums.PublicChatParseIssue;
import mcbot.agent.runtime.enums.PublicChatReplyFormat;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.agent.runtime.enums.QueryTerminalReason;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.common.basic.BasicResult;

@Data
public class QueryLoopResult implements BasicResult {
    private QueryTerminalReason reason;
    private PublicChatReplyType publicReplyType;
    private PublicChatReplyFormat publicReplyFormat;
    private PublicChatParseIssue publicParseIssue;
    private PublicToolIssue publicToolIssue;
    private boolean walkRecoveryNotice;
    private PublicChatControl publicControl;
    private List<PublicActionResult> publicActions = List.of();
    private String assistantText;
    private int modelTurns;
}
