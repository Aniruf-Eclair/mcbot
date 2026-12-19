package mcbot.agent.context.domain;

import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.json.table.annotation.JsonTable;
import mcbot.common.json.table.domain.JsonTableRaw;

@Data
@EqualsAndHashCode(callSuper = true)
@JsonTable("agent_context")
public final class ChatConfigRaw extends JsonTableRaw {
    private Map<String, Integer> values = Map.of();
}
