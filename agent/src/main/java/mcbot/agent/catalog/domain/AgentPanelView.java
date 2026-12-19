package mcbot.agent.catalog.domain;

import java.util.Map;
import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Both pages on open, only the committed page on apply. */
@Data
public final class AgentPanelView implements BasicResult {
    private final AgentSettingsView models;
    private final Map<String, Integer> context;
}
