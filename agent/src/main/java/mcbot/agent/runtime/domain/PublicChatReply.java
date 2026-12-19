package mcbot.agent.runtime.domain;

import java.util.List;
import lombok.Data;
import mcbot.agent.runtime.enums.PublicChatControl;
import mcbot.agent.runtime.enums.PublicChatParseIssue;
import mcbot.agent.runtime.enums.PublicChatReplyFormat;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.common.basic.BasicResult;

@Data
public final class PublicChatReply implements BasicResult {
    private final PublicChatReplyType type;
    private final PublicChatReplyFormat format;
    private final List<String> messages;
    private final List<PublicChatScript> scripts;
    private final List<String> stampedLines;
    private final PublicChatControl control;
    private final PublicChatParseIssue parseIssue;
    /** Tool result blocks verified against this query's {@link mcbot.agent.runtime.PublicActions}. */
    private final int receiptCount;
}
