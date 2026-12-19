package mcbot.mcp.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;
import mcbot.common.basic.BasicResult;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class McpStatusView implements BasicResult {
    private String instance;
    private String world;
    private List<McpClientInfo> clients;
}
