package mcbot.mcp.domain;

import lombok.Data;
import mcbot.common.basic.BasicParam;

@Data
public class McpClientInfo implements BasicParam {
    private String name;
    private String version;
    private Long started;
    private Long lastSeen;
    private String method;
    private String lastTool;
    private Boolean ended;
}
