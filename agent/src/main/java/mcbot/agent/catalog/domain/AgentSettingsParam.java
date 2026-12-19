package mcbot.agent.catalog.domain;

import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import mcbot.common.basic.BasicParam;

/** Client to server. Only changed provider slots are included. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public final class AgentSettingsParam implements BasicParam {
    private String defaultProvider;
    @ToString.Exclude private Map<String, AgentProviderEdit> providers;
    private boolean thinkingOff;
    private boolean devPrompt;
}
