package mcbot.agent.integration.chat;

import lombok.RequiredArgsConstructor;
import mcbot.agent.context.domain.PublicChatPlayerPlacement;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.LookOrientation;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.PlayerRef;

/** Samples a chatting player's placement and view on the server thread. */
@RequiredArgsConstructor
public final class AgentPublicChatPlayerReader {
    private final PlayerRead players;

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    public PublicChatPlayerPlacement snapshot(@InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE}) PlayerRef player) {
        try {
            if (!players.online(player)) return null;
            EntitySnapshot entity = players.read(player);
            if (entity == null || !entity.alive()) return null;
            var position = entity.placement().position();
            String dimension = entity.ref().dimensionKey();
            var look = entity.view().map(view -> LookOrientation.fromAngles(view.yaw(), view.pitch())).orElse(null);
            var placement = new PublicChatPlayerPlacement(dimension, position.x(), position.y(), position.z(), look);
            return placement.complete() ? placement : null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }
}