package mcbot.agent.runtime.domain;

import java.util.List;
import java.util.Map;
import lombok.Data;
import lombok.ToString;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.common.basic.BasicResult;

/** References have already been resolved within one model reply. */
@Data
public final class PublicChatScript implements BasicResult {
    @ToString.Exclude private final String source;
    private final Map<LuaOutcome, List<String>> messages;
}
