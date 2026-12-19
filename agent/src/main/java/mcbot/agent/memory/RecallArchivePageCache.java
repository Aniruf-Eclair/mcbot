package mcbot.agent.memory;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;

/** Per recall-query cache of archive page reads; not shared across queries. */
final class RecallArchivePageCache {
    private final Map<String, List<PublicChatTurn>> pages = new HashMap<>();

    List<PublicChatTurn> turns(ChatJournal journal, String archiveId) throws IOException {
        List<PublicChatTurn> cached = pages.get(archiveId);
        if (cached != null) return cached;
        List<PublicChatTurn> loaded = journal.read(archiveId);
        pages.put(archiveId, loaded);
        return loaded;
    }

    PublicChatLine findPlayerByChatEventId(ChatJournal journal, String eventId) throws IOException {
        if (eventId == null || eventId.isBlank()) return null;
        for (String archiveId : journal.archiveIdsNewestFirst()) {
            var player = RecallChatSpeaker.playerFromTurns(turns(journal, archiveId), eventId);
            if (player != null) return player;
        }
        return null;
    }
}