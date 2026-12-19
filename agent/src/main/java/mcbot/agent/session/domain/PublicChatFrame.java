package mcbot.agent.session.domain;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.common.basic.BasicResult;

@Data
@AllArgsConstructor
@RequiredArgsConstructor
public final class PublicChatFrame implements BasicResult {
    private final PublicChatLine current;
    private final String summary;
    private final List<PublicChatTurn> turns;
    @Setter(AccessLevel.NONE)
    private String recalledHistory;
    @Setter(AccessLevel.NONE)
    private Integer compactedTurns;
}
