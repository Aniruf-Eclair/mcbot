package mcbot.agent.context;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;

/** EventId extraction and compaction floor from protected turns and leases. */
public final class ProtectedEvents {
    private ProtectedEvents() {}

    public static Set<String> eventIdsForTurn(PublicChatTurn turn) {
        var ids = new HashSet<String>();
        addLine(turn.getPlayer(), ids);
        addLine(turn.getAssistant(), ids);
        return ids;
    }

    public static Set<String> recentEventIds(
            List<PublicChatTurn> turns, int protectedTurns) {
        if (turns.isEmpty() || protectedTurns <= 0) return Set.of();
        int start = Math.max(0, turns.size() - protectedTurns);
        var ids = new HashSet<String>();
        for (int i = start; i < turns.size(); i++) ids.addAll(eventIdsForTurn(turns.get(i)));
        return ids;
    }

    public static int minKeptTurns(
            List<PublicChatTurn> turns,
            Set<String> protectedEventIds,
            int configProtectedTurns) {
        int floor = Math.max(0, configProtectedTurns);
        if (turns.isEmpty() || protectedEventIds == null || protectedEventIds.isEmpty()) return floor;
        int earliest = turns.size();
        for (int i = 0; i < turns.size(); i++) {
            if (containsAny(eventIdsForTurn(turns.get(i)), protectedEventIds)) {
                earliest = Math.min(earliest, i);
            }
        }
        if (earliest >= turns.size()) return floor;
        int suffix = turns.size() - earliest;
        return Math.max(floor, suffix);
    }

    public static int maxArchivablePrefix(List<PublicChatTurn> turns, Set<String> protectedEventIds, int configProtectedTurns) {
        int minKept = minKeptTurns(turns, protectedEventIds, configProtectedTurns);
        return Math.max(0, turns.size() - minKept);
    }

    public static int turnIndexOfEvent(List<PublicChatTurn> turns, String eventId) {
        if (eventId == null) return -1;
        for (int i = 0; i < turns.size(); i++) {
            if (eventIdsForTurn(turns.get(i)).contains(eventId)) return i;
        }
        return -1;
    }

    private static boolean containsAny(Set<String> candidate, Set<String> protectedEventIds) {
        for (String id : candidate) {
            if (protectedEventIds.contains(id)) return true;
        }
        return false;
    }

    private static void addLine(PublicChatLine line, Set<String> ids) {
        if (line == null || line.getUuid() == null || line.getUuid().isBlank()) return;
        ids.add(line.getUuid());
    }
}