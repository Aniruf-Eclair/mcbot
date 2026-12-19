package mcbot.agent.memory;

import static mcbot.agent.context.constant.ChatLimits.MAX_RECALL_TOKENS;
import static mcbot.agent.context.constant.ChatLimits.RECALL_ITEMS;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.RecallCandidate;
import mcbot.agent.memory.domain.RecallSelection;
import mcbot.agent.memory.domain.RecallSelectionDiagnostics;

/** Context overlap filter, dedupe by marginal value, and greedy knapsack under item and token caps. */
final class RecallCandidateSelector {
    private RecallCandidateSelector() {}

    static RecallSelection select(
            List<RecallCandidate> pool,
            RecallParam budget,
            Set<String> contextEventIds,
            Set<String> protectionEventIds) {
        int collected = pool.size();
        Set<String> blocked = union(contextEventIds, protectionEventIds);
        List<RecallCandidate> surviving = new ArrayList<>();
        int droppedOverlap = 0;
        for (RecallCandidate row : pool) {
            if (overlapsVisibleContext(row, blocked)) {
                droppedOverlap++;
                continue;
            }
            surviving.add(row);
        }
        int beforeDedup = surviving.size();
        surviving = dedupeMarginalValue(surviving);
        int droppedDedup = beforeDedup - surviving.size();
        surviving = suppressImpressionsRedundantWithChat(surviving);

        int maxItems = RECALL_ITEMS;
        int maxTokens = budget.getMaxTokens() == null ? MAX_RECALL_TOKENS : budget.getMaxTokens();
        List<RecallCandidate> chosen = knapsack(surviving, budget, maxItems, maxTokens);

        List<RecallHit> chatHits = new ArrayList<>();
        List<MemoryImpression> impressions = new ArrayList<>();
        int selectedChat = 0;
        int selectedImpression = 0;
        int selectedTokens = 0;
        for (RecallCandidate row : chosen) {
            int cost = row.getTokenEstimate() > 0 ? row.getTokenEstimate() : 1;
            selectedTokens += cost;
            if (row.getChatHit() != null) {
                chatHits.add(row.getChatHit());
                selectedChat++;
            } else if (row.getImpression() != null) {
                impressions.add(row.getImpression());
                selectedImpression++;
            }
        }
        var diagnostics = new RecallSelectionDiagnostics(
                collected, droppedOverlap, droppedDedup, chosen.size(), selectedChat, selectedImpression,
                selectedTokens);
        return new RecallSelection(
                List.copyOf(chosen), List.copyOf(chatHits), List.copyOf(impressions), diagnostics);
    }

    private static boolean overlapsVisibleContext(RecallCandidate candidate, Set<String> blocked) {
        if (blocked.isEmpty()) return false;
        if (candidate.getSourceEventIds() != null) {
            for (String id : candidate.getSourceEventIds()) {
                if (blocked.contains(id)) return true;
            }
        }
        return false;
    }

    private static List<RecallCandidate> dedupeMarginalValue(List<RecallCandidate> rows) {
        var ordered = new ArrayList<>(rows);
        ordered.sort(Comparator.comparingDouble(RecallCandidate::getScore).reversed());
        var kept = new ArrayList<RecallCandidate>();
        var usedKeys = new HashSet<String>();
        for (RecallCandidate row : ordered) {
            var keys = marginalKeys(row);
            boolean conflicts = false;
            for (String key : keys) {
                if (usedKeys.contains(key)) {
                    conflicts = true;
                    break;
                }
            }
            if (conflicts) continue;
            kept.add(row);
            usedKeys.addAll(keys);
        }
        return kept;
    }

    private static Set<String> marginalKeys(RecallCandidate row) {
        var keys = new HashSet<String>();
        if (row.getDedupeKey() != null) keys.add("dedupe:" + row.getDedupeKey());
        if (row.getImpression() != null && row.getSourceEventIds() != null) {
            for (String id : row.getSourceEventIds()) keys.add("imp-event:" + id);
        }
        return keys;
    }

    private static List<RecallCandidate> suppressImpressionsRedundantWithChat(List<RecallCandidate> rows) {
        Set<String> shadowed = new HashSet<>();
        for (RecallCandidate row : rows) {
            if (!chatSuppressesMatchingImpressions(row) || row.getSourceEventIds() == null) continue;
            shadowed.addAll(row.getSourceEventIds());
        }
        if (shadowed.isEmpty()) return rows;
        var kept = new ArrayList<RecallCandidate>();
        for (RecallCandidate row : rows) {
            if (row.getImpression() == null || row.getSourceEventIds() == null) {
                kept.add(row);
                continue;
            }
            boolean drop = false;
            for (String id : row.getSourceEventIds()) {
                if (shadowed.contains(id)) {
                    drop = true;
                    break;
                }
            }
            if (!drop) kept.add(row);
        }
        return kept;
    }

    private static boolean chatSuppressesMatchingImpressions(RecallCandidate chat) {
        var hit = chat.getChatHit();
        if (hit == null || hit.getTurn() == null) return false;
        var turn = hit.getTurn();
        if (turn.getActions() != null && !turn.getActions().isEmpty()) return true;
        var item = hit.getItem();
        return item == null || "excerpt".equals(item.getKind());
    }

    private static List<RecallCandidate> knapsack(
            List<RecallCandidate> rows, RecallParam budget, int maxItems, int maxTokens) {
        var ordered = new ArrayList<>(rows);
        ordered.sort(Comparator.comparingDouble(RecallCandidate::getScore).reversed()
                .thenComparing(c -> -c.getTokenEstimate()));
        List<RecallCandidate> chosen = new ArrayList<>();
        int usedTokens = 0;
        for (RecallCandidate row : ordered) {
            if (chosen.size() >= maxItems) break;
            int cost = row.getTokenEstimate() > 0 ? row.getTokenEstimate() : 1;
            if (usedTokens + cost > maxTokens) continue;
            chosen.add(row);
            usedTokens += cost;
        }
        return chosen;
    }

    private static Set<String> union(Set<String> left, Set<String> right) {
        var out = new HashSet<String>();
        if (left != null) out.addAll(left);
        if (right != null) out.addAll(right);
        return out;
    }
}