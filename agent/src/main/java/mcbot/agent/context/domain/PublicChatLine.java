package mcbot.agent.context.domain;

import java.util.UUID;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Setter;
import mcbot.common.basic.BasicResult;

/** The sender is absent on assistant replies and unstamped legacy player messages. */
@Data
public final class PublicChatLine implements BasicResult {
    private final String uuid;
    private final String recordedAt;
    private final String sender;
    private final String text;
    @Setter(AccessLevel.NONE)
    private UUID playerUuid;
    private final PublicChatPlayerPlacement placement;

    public PublicChatLine(String uuid,
            String recordedAt, String sender,
            String text) {
        this(uuid, recordedAt, sender, text, null, null);
    }

    public PublicChatLine(
            String uuid,
            String recordedAt,
            String sender,
            String text,
            UUID playerUuid) {
        this(uuid, recordedAt, sender, text, playerUuid, null);
    }

    public PublicChatLine(
            String uuid,
            String recordedAt,
            String sender,
            String text,
            UUID playerUuid,
                          PublicChatPlayerPlacement placement) {
        this.uuid = uuid;
        this.recordedAt = recordedAt;
        this.sender = sender;
        this.text = text;
        this.playerUuid = playerUuid;
        this.placement = placement;
    }
}