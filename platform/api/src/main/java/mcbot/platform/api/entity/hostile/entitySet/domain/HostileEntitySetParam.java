package mcbot.platform.api.entity.hostile.entitySet.domain;

import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.player.PlayerRef;

/** Input for grouping currently hostile entities around a player by spatial connectivity. */
@Data
public class HostileEntitySetParam implements BasicParam {
    @InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE})
    @NonNull PlayerRef player;
    @InfoParam(ParamTag.CONSTRAINT)
    double maxGap;
}