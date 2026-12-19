package mcbot.platform.api.entity.player.entitySet.domain;

import java.util.List;
import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.player.PlayerRef;

/** Input for grouping online players by spatial connectivity of their body positions. */
@Data
public class PlayerEntitySetParam implements BasicParam {
    @InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE})
    @NonNull List<PlayerRef> players;
    @InfoParam(ParamTag.CONSTRAINT)
    double maxGap;
}