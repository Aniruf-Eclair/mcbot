package mcbot.agent.context.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public final class Message implements BasicParam {
    private final String uuid;
    private final String role;
    private final List<TextBlock> content;
    private TranscriptTool tool;
}
