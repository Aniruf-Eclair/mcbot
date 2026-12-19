package mcbot.agent.memory;

import java.io.IOException;
import java.util.List;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.memory.domain.ChatSource;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.enums.MemorySourceKind;

/** Resolves archived player identity for chat-sourced impressions and applies {@link RecallIdentityGate}. */
final class RecallChatSpeaker {
    private RecallChatSpeaker() {}

    static boolean impressionEligible(
            ChatJournal journal,
            PublicChatLine current,
            MemoryImpression impression,
            RecallArchivePageCache archivePages) {
        boolean hasChat = false;
        for (MemorySource source : impression.getSources()) {
            if (source.getKind() == MemorySourceKind.CHAT) hasChat = true;
        }
        if (!hasChat) return true;

        var query = RecallCandidateScorer.queryTerms(current);
        if (query.isEmpty() && !RecallIdentityGate.personalQuery(current)) return false;

        boolean personal = RecallIdentityGate.personalQuery(current);
        String textLower = RecallIdentityGate.lowerText(current);
        for (MemorySource source : impression.getSources()) {
            if (source.getKind() != MemorySourceKind.CHAT) continue;
            if (!chatSourceEligible(
                    journal,
                    current,
                    impression,
                    source.getChat(),
                    query,
                    textLower,
                    personal,
                    archivePages)) {
                return false;
            }
        }
        return true;
    }

    private static boolean chatSourceEligible(
            ChatJournal journal,
            PublicChatLine current,
            MemoryImpression impression,
            ChatSource chat,
            java.util.Set<String> query,
            String textLower,
            boolean personal,
            RecallArchivePageCache archivePages) {
        PublicChatLine archivedPlayer;
        try {
            archivedPlayer = resolvePlayer(journal, chat, archivePages);
        } catch (IOException unavailable) {
            return false;
        }
        if (archivedPlayer == null) return false;
        if (RecallIdentityGate.skipArchivedPlayerTurn(current, archivedPlayer)) return false;
        return RecallIdentityGate.offerVisible(
                current,
                archivedPlayer,
                query,
                textLower,
                personal,
                impression.getText(),
                impression.getContentKind(),
                false);
    }

    static PublicChatLine resolvePlayer(ChatJournal journal, ChatSource chat) throws IOException {
        return resolvePlayer(journal, chat, null);
    }

    static PublicChatLine resolvePlayer(ChatJournal journal, ChatSource chat, RecallArchivePageCache archivePages)
            throws IOException {
        if (chat == null || chat.getEventId() == null) return null;
        if (chat.getPlayerUuid() != null || (chat.getSenderDisplay() != null && !chat.getSenderDisplay().isBlank())) {
            return new PublicChatLine(
                    chat.getEventId(),
                    "",
                    chat.getSenderDisplay(),
                    "",
                    chat.getPlayerUuid());
        }
        if (chat.getScopeArchiveId() != null && !chat.getScopeArchiveId().isBlank()) {
            List<PublicChatTurn> turns = archivePages == null
                    ? journal.read(chat.getScopeArchiveId())
                    : archivePages.turns(journal, chat.getScopeArchiveId());
            return playerFromTurns(turns, chat.getEventId());
        }
        return archivePages == null
                ? journal.findPlayerByChatEventId(chat.getEventId())
                : archivePages.findPlayerByChatEventId(journal, chat.getEventId());
    }

    static PublicChatLine playerFromTurns(List<PublicChatTurn> turns, String eventId) {
        for (PublicChatTurn turn : turns) {
            var player = turn.getPlayer();
            var assistant = turn.getAssistant();
            if (eventId.equals(player.getUuid()) || eventId.equals(assistant.getUuid())) {
                return player;
            }
        }
        return null;
    }
}