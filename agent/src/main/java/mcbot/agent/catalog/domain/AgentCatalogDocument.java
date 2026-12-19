package mcbot.agent.catalog.domain;

import java.util.Map;
import lombok.Data;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.common.basic.BasicResult;

/** Instance configuration. Changes.chat_id is reserved for future session binding. */
@Data
public class AgentCatalogDocument implements BasicResult {
    private String defaultProvider;
    private Map<AgentProvider, AgentCatalogProviderSlot> providers;
    private boolean minecraftThinkingOff;
    private boolean minecraftDevPrompt;
    private Long updatedAt;
}