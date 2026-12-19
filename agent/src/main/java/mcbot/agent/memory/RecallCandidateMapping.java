package mcbot.agent.memory;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.domain.RecallCandidate;
import mcbot.agent.memory.enums.MemorySourceKind;
import mcbot.agent.memory.enums.RecallSource;
import mcbot.agent.memory.enums.UsageMode;

/** Maps chat hits and impressions into {@link RecallCandidate} with stable dedupe keys. */
final class RecallCandidateMapping {
    private RecallCandidateMapping() {}

    static RecallSource chatSource(RecallHit hit) {
        var item = hit.getItem();
        if (item == null) return RecallSource.CHAT_ACTION_OUTCOME;
        if ("excerpt".equals(item.getKind())) return RecallSource.CHAT_RAW_EXCERPT;
        return RecallSource.CHAT_SEGMENT_ITEM;
    }

    static RecallSource impressionSource(MemoryImpression impression) {
        MemorySourceKind kind = primaryKind(impression);
        if (kind == MemorySourceKind.OBSERVATION) return RecallSource.IMPRESSION_OBSERVATION;
        if (kind == MemorySourceKind.ACTION) return RecallSource.IMPRESSION_ACTION;
        return RecallSource.IMPRESSION_CHAT_QUOTE;
    }

    static String chatDedupeKey(RecallHit hit) {
        var turn = hit.getTurn();
        var item = hit.getItem();
        if (item == null) return turn.getPlayer().getUuid() + "/actions";
        boolean assistant = "assistant".equals(item.getSource());
        var line = assistant ? turn.getAssistant() : turn.getPlayer();
        return line.getUuid() + "/" + item.getQuote();
    }

    static String impressionDedupeKey(MemoryImpression impression) {
        return impression.getImpressionId();
    }

    static Set<String> chatSourceEventIds(RecallHit hit) {
        var ids = new HashSet<String>();
        var turn = hit.getTurn();
        if (turn == null) return Set.of();
        if (turn.getPlayer() != null) ids.add(turn.getPlayer().getUuid());
        if (turn.getAssistant() != null) ids.add(turn.getAssistant().getUuid());
        var item = hit.getItem();
        if (item == null) return Set.copyOf(ids);
        boolean assistant = "assistant".equals(item.getSource());
        PublicChatLine cited = assistant ? turn.getAssistant() : turn.getPlayer();
        ids.add(cited.getUuid());
        return Set.copyOf(ids);
    }

    static Set<String> impressionSourceEventIds(MemoryImpression impression) {
        var ids = new HashSet<String>();
        if (impression.getSources() == null) return Set.of();
        for (MemorySource row : impression.getSources()) {
            if (row == null || row.getKind() == null) continue;
            switch (row.getKind()) {
                case CHAT -> {
                    if (row.getChat() != null && row.getChat().getEventId() != null) {
                        ids.add(row.getChat().getEventId());
                    }
                }
                case ACTION -> {
                    if (row.getAction() != null && row.getAction().getOutcomeEventId() != null) {
                        ids.add(row.getAction().getOutcomeEventId());
                    }
                }
                default -> { }
            }
        }
        return Set.copyOf(ids);
    }

    static String chatUsageHint() {
        return "clue";
    }

    static String impressionUsageHint(UsageMode mode) {
        if (mode == null) return "requiresVerification";
        return switch (mode) {
            case FACT -> "fact";
            case CLUE -> "clue";
            case REQUIRES_VERIFICATION -> "requiresVerification";
        };
    }

    static String chatCandidateId(RecallHit hit) {
        return "chat:" + chatDedupeKey(hit);
    }

    static String impressionCandidateId(MemoryImpression impression) {
        return "imp:" + impression.getImpressionId();
    }

    static RecallCandidate chat(PublicChatLine current, RecallHit hit, double score, int tokenEstimate) {
        return new RecallCandidate(
                chatCandidateId(hit),
                chatSource(hit),
                score,
                tokenEstimate,
                hit,
                null,
                chatDedupeKey(hit),
                chatSourceEventIds(hit),
                chatUsageHint());
    }

    static RecallCandidate impression(
            MemoryImpression impression, double score, int tokenEstimate, UsageMode usageMode) {
        return new RecallCandidate(
                impressionCandidateId(impression),
                impressionSource(impression),
                score,
                tokenEstimate,
                null,
                impression,
                impressionDedupeKey(impression),
                impressionSourceEventIds(impression),
                impressionUsageHint(usageMode));
    }

    private static MemorySourceKind primaryKind(MemoryImpression impression) {
        for (MemorySource row : impression.getSources()) {
            if (row != null && row.getKind() != null) return row.getKind();
        }
        return MemorySourceKind.CHAT;
    }
}