package mcbot.agent.catalog.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import mcbot.common.basic.BasicParam;

/** An empty replacementKey keeps the server-side credential. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@ToString(onlyExplicitlyIncluded = true)
public final class AgentProviderEdit implements BasicParam {
    private String model;
    private String baseUrl;
    private String replacementKey;
}
