package mcbot.agent.context.domain;

import java.util.Map;
import lombok.Data;
import mcbot.common.basic.BasicParam;

/** One native tool invocation, including any opaque signature attached to its Gemini part. */
@Data
public class ToolCall implements BasicParam {
    private String id;
    private String name;
    private Map<String, Object> arguments;
    private String thoughtSignature;
    /** Stable in-query protection key; {@link #id} remains the provider tool_call_id. */
    private transient String runtimeInvocationId;
}
