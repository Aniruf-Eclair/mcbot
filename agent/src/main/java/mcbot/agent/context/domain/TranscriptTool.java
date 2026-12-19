package mcbot.agent.context.domain;

import java.util.List;
import java.util.Map;
import lombok.Data;

/** Assistant invocation batch or one matching result. Absent on legacy text messages. */
@Data
public final class TranscriptTool {
    private List<Call> calls;
    private String id;
    private String name;
    private boolean error;

    @Data
    public static final class Call {
        private final String id;
        private final String name;
        private final Map<String, Object> arguments;
        private final String thoughtSignature;
    }
}
