package mcbot.agent.catalog.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import mcbot.common.basic.BasicParam;

/** Stored field names follow AgentProviderSlot in the TS runtime. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AgentCatalogProviderSlot implements BasicParam {
    private String api_key;
    private String base_url;
    private String model;
    private boolean supports_thinking;
    private boolean supports_thinking_effort;
    private boolean supports_image_input;
}