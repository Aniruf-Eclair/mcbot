package mcbot.agent.catalog.domain;

import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import mcbot.common.basic.BasicResult;

/** Server to client. No credentials or key fragments. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public final class AgentSettingsView implements BasicResult {
    private String defaultProvider;
    private Map<String, AgentProviderView> providers;
    private boolean thinkingOff;
    private boolean devPrompt;
}
