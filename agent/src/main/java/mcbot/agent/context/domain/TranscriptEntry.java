package mcbot.agent.context.domain;

import java.util.List;
import java.util.UUID;
import lombok.Data;
import mcbot.common.basic.BasicResult;

@Data
public final class TranscriptEntry implements BasicResult {
    private final String uuid;
    private final String role;
    private final List<TextBlock> content;
    private final String recordedAt;
    private TranscriptTool tool;
    private boolean publicChat;
    private UUID playerUuid;
    private List<PublicChatAction> actions;
}
