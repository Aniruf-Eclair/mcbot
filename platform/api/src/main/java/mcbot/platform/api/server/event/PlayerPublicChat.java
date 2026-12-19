package mcbot.platform.api.server.event;

import lombok.Data;
import lombok.NonNull;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.player.PlayerRef;

/** Ordinary public message from a human player. Commands and system broadcasts are excluded. */
@Data
public final class PlayerPublicChat implements ServerEvent {
    @InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE})
    @NonNull private final PlayerRef player;
    @InfoParam(ParamTag.NAME)
    @NonNull private final String playerName;
    @InfoParam(ParamTag.DETAIL)
    @NonNull private final String text;
}
