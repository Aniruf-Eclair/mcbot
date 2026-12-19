package mcbot.platform.api.entity.player;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntitySnapshot;

/**
 * Reads players on the platform thread, excluding the bound {@link
 * mcbot.platform.api.aniruf.AnirufRef}. The controlled body is read via {@link
 * mcbot.platform.api.entity.EntityRead} / aniruf ports, not {@link PlayerRef}.
 */
public interface PlayerRead {
    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    EntitySnapshot read(@InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE}) PlayerRef player);

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    boolean online(@InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE}) PlayerRef player);
}