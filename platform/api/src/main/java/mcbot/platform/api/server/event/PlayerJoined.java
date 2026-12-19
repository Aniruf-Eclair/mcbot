package mcbot.platform.api.server.event;

import lombok.NonNull;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.player.PlayerRef;

/** A human player finished logging in on the server. */
public record PlayerJoined(
        @InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE}) @NonNull PlayerRef player) implements ServerEvent {}