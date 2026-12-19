package mcbot.agent.context.domain;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.common.basic.BasicResult;

@Data
@AllArgsConstructor
@RequiredArgsConstructor
public final class PublicChatTurn implements BasicResult {
    private final PublicChatLine player;
    private final PublicChatLine assistant;
    private final boolean silent;
    /** Absent on legacy exchanges. An empty list positively records that nothing ran. */
    @Setter(AccessLevel.NONE)
    private List<PublicChatAction> actions;
    /** The closing line is an execution marker. Neither speaker's text may be replayed. */
    @Setter(AccessLevel.NONE)
    private boolean actionsOnly;
}
