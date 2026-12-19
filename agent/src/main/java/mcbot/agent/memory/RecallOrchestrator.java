package mcbot.agent.memory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.RecallCandidate;
import mcbot.agent.memory.domain.RecallSelection;
import mcbot.agent.memory.enums.UsageMode;

/**
 * M3 recall orchestration: unifies {@link SegmentRecall} chat hits and {@link ImpressionIndex}
 * impressions into a scored candidate pool and budgeted selection. Does not inject into live
 * sessions; live injection uses {@link mcbot.agent.session.PublicChatSession} recall wiring.
 */
public final class RecallOrchestrator {
    private RecallOrchestrator() {}

  public static List<RecallCandidate> candidates(
            ChatJournal journal,
            PublicChatLine current,
            long sessionGeneration,
            RecallParam tokenBudget)
            throws IOException {
        List<RecallCandidate> pool = new ArrayList<>();
        pool.addAll(chatCandidates(journal, current, tokenBudget));
        pool.addAll(impressionCandidates(journal, current, sessionGeneration, tokenBudget));
        return List.copyOf(pool);
    }

    /**
     * Scores, dedupes, and selects within {@link mcbot.agent.context.constant.ChatLimits#RECALL_ITEMS}
     * and {@code budget.maxTokens}. Drops candidates whose {@link RecallCandidate#getSourceEventIds()}
     * intersect visible context or optional protection event ids (protection &gt; recall).
     */
    public static RecallSelection select(
            List<RecallCandidate> pool,
            RecallParam budget,
            Set<String> contextEventIds,
            Set<String> protectionEventIds) {
        return RecallCandidateSelector.select(pool, budget, contextEventIds, protectionEventIds);
    }

    private static List<RecallCandidate> chatCandidates(
            ChatJournal journal, PublicChatLine current, RecallParam tokenBudget) throws IOException {
        Set<String> query = RecallCandidateScorer.queryTerms(current);
        if (query.isEmpty()) return List.of();
        List<RecallHit> hits = journal.recall(current);
        List<RecallCandidate> rows = new ArrayList<>(hits.size());
        for (RecallHit hit : hits) {
            double score = RecallCandidateScorer.scoreChat(current, hit, query);
            rows.add(RecallCandidateMapping.chat(current, hit, score, 0));
        }
        return rows;
    }

    private static List<RecallCandidate> impressionCandidates(
            ChatJournal journal,
            PublicChatLine current,
            long sessionGeneration,
            RecallParam tokenBudget) {
        Set<String> query = RecallCandidateScorer.queryTerms(current);
        if (query.isEmpty()) return List.of();
        long now = RecallTimeSemantics.parsePlayerRecordedAt(current.getRecordedAt());
        List<MemoryImpression> impressions = journal.recallEligibleImpressions();
        var archivePages = new RecallArchivePageCache();
        List<RecallCandidate> rows = new ArrayList<>();
        for (MemoryImpression impression : impressions) {
            if (ImpressionRecallMatch.overlapTerms(query, impression) == 0) continue;
            if (!RecallChatSpeaker.impressionEligible(journal, current, impression, archivePages)) continue;
            UsageMode usage = RecallCandidateScorer.runtimeUsage(impression, now);
            double score = RecallCandidateScorer.scoreImpression(impression, query, now, usage);
            if (score <= 0) continue;
            rows.add(RecallCandidateMapping.impression(impression, score, 0, usage));
        }
        return rows;
    }

}