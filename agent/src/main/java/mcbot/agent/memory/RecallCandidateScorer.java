package mcbot.agent.memory;

import static mcbot.agent.memory.SegmentIndex.terms;
import static mcbot.agent.memory.constant.MemoryLimits.QUERY_TERMS;

import java.util.Set;
import mcbot.agent.context.SegmentSummaries;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.memory.ImpressionUsageModes;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.UsageModeParam;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.UsageMode;

/** Local feature scores for knapsack ordering; no LLM. */
final class RecallCandidateScorer {
    private static final long DECAY_MILLIS = 7L * 24 * 60 * 60 * 1000;

    private RecallCandidateScorer() {}

    static double scoreChat(PublicChatLine current, RecallHit hit, Set<String> query) {
        var item = hit.getItem();
        if (item == null) return 3.0;
        var words = terms(item.getQuote());
        words.retainAll(query);
        var turn = hit.getTurn();
        var player = turn.getPlayer();
        boolean own = RecallIdentityGate.own(current, player);
        String text = RecallIdentityGate.lowerText(current);
        boolean named = RecallIdentityGate.namedInQuery(query, text, player);
        boolean raw = "excerpt".equals(item.getKind());
        return words.size() * 4.0
                + (own ? 3.0 : 0.0)
                + (named ? 4.0 : 0.0)
                + (SegmentSummaries.revises(item) ? 2.0 : 0.0)
                + (raw ? 0.0 : 1.0);
    }

    static double scoreImpression(
            MemoryImpression impression, Set<String> query, long nowMillis, UsageMode usageMode) {
        int overlap = ImpressionRecallMatch.overlapTerms(query, impression);
        if (overlap == 0) return 0.0;
        double score = overlap * 4.0;
        KnowledgeAttr attr = impression.getKnowledgeAttr();
        if (attr == KnowledgeAttr.WORLD_STATE) score += 2.0;
        else if (attr == KnowledgeAttr.HISTORICAL) score += 1.0;
        if (usageMode == UsageMode.FACT) score += 2.0;
        else if (usageMode == UsageMode.CLUE) score += 1.0;
        if ("location".equals(impression.getContentKind()) || "commitment".equals(impression.getContentKind())) {
            score += 2.0;
        }
        if (RecallTimeSemantics.mayApplyAgeDecay(impression, nowMillis)) {
            long age = nowMillis - impression.getObservedAt();
            if (age >= DECAY_MILLIS) {
                score *= 0.85;
            }
        }
        return score;
    }

    static UsageMode runtimeUsage(MemoryImpression impression, long nowMillis) {
        if (impression == null) return UsageMode.REQUIRES_VERIFICATION;
        UsageModeParam param = new UsageModeParam(
                impression.getKnowledgeAttr(),
                impression.getProvenance(),
                null,
                impression.getLastVerifiedAt(),
                null,
                impression.getEvidenceAvailability(),
                nowMillis,
                null);
        return ImpressionUsageModes.compute(param);
    }

    static Set<String> queryTerms(PublicChatLine current) {
        return terms(RecallIdentityGate.lowerText(current), QUERY_TERMS);
    }

}