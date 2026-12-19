package mcbot.agent.catalog.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import mcbot.common.basic.BasicResult;

@Data
@NoArgsConstructor
@AllArgsConstructor
public final class AgentProviderView implements BasicResult {
    private String model;
    private String baseUrl;
    private boolean hasKey;
}
