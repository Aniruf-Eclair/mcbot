package mcbot.agent.catalog.domain;

import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.json.table.annotation.JsonTable;
import mcbot.common.json.table.domain.JsonTableRaw;

/** Flat snake_case columns for the instance's single Minecraft catalog. */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonTable("agent_catalog")
public final class AgentCatalogRaw extends JsonTableRaw {
    private String default_provider;
    private Map<String, AgentCatalogProviderSlot> providers = new LinkedHashMap<>();
    private boolean minecraft_thinking_off;
    private boolean minecraft_dev_prompt;
}