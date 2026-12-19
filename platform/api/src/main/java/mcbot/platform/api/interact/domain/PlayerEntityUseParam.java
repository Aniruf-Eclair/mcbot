package mcbot.platform.api.interact.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NonNull;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;

/** Facts captured at the native player's specific interaction, before the fallback hand can run. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class PlayerEntityUseParam extends AnirufParam {
    @InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE})
    @NonNull private final PlayerRef player;
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    @NonNull private final EntityRef target;
    @InfoParam(ParamTag.STATUS)
    private final boolean mainHand;
    @InfoParam(ParamTag.STATUS)
    private final boolean spectator;
    @InfoParam(ParamTag.STATUS)
    private final boolean targetAlive;
    @InfoParam(ParamTag.SOURCE)
    private final boolean clientSide;
}
