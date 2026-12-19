package mcbot.agent.catalog.domain;

import java.util.Map;
import lombok.Data;
import lombok.ToString;
import mcbot.common.basic.BasicParam;

/** Exactly one page. Neither schema metadata nor the expected snapshot comes from the client. */
@Data
public final class AgentPanelParam implements BasicParam {
    @ToString.Exclude private final AgentSettingsParam models;
    private final Map<String, Integer> context;
}
