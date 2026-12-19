package mcbot.agent.memory.domain;

import java.util.UUID;
import lombok.Data;
import mcbot.common.basic.BasicParam;

/** Archived or live chat transcript row identity. */
@Data
public final class ChatSource implements BasicParam {
    private final String scopeArchiveId;
    private final String eventId;
    /** MC player UUID stamped on the archived turn's player line when known. */
    private final UUID playerUuid;
    /** Player display name at archive time (not assistant). */
    private final String senderDisplay;

    public ChatSource(String scopeArchiveId, String eventId) {
        this(scopeArchiveId, eventId, null, null);
    }

    public ChatSource(String scopeArchiveId, String eventId, UUID playerUuid, String senderDisplay) {
        this.scopeArchiveId = scopeArchiveId;
        this.eventId = eventId;
        this.playerUuid = playerUuid;
        this.senderDisplay = senderDisplay;
    }
}