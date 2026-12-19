package mcbot.agent.session;

import com.google.gson.JsonArray;
import java.util.ArrayList;
import java.util.List;
import mcbot.agent.context.RecallProjection;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.RecallCandidate;

/** Meters recall rows the way live sessions embed {@code recalled_history} on the player envelope. */
final class RecallEnvelopeMeter {
    private RecallEnvelopeMeter() {}

    static List<RecallCandidate> attachTokenEstimates(List<RecallCandidate> pool, RecallParam budget) {
        if (pool.isEmpty()) return pool;
        var rows = new ArrayList<RecallCandidate>(pool.size());
        for (RecallCandidate candidate : pool) {
            rows.add(withTokens(candidate, budget));
        }
        return List.copyOf(rows);
    }

    private static int chatTokens(RecallHit hit, RecallParam budget) {
        String json = RecallProjection.render(budget, List.of(hit));
        if (json.isEmpty()) return 1;
        return Math.max(1, budget.getEstimate().applyAsInt(json));
    }

    private static int impressionTokens(MemoryImpression impression, String usageHint, RecallParam budget) {
        var out = new JsonArray();
        out.add(ImpressionRecallProjection.project(impression, usageHint));
        return Math.max(1, budget.getEstimate().applyAsInt(out.toString()));
    }

    private static RecallCandidate withTokens(RecallCandidate candidate, RecallParam budget) {
        int tokens;
        if (candidate.getChatHit() != null) {
            tokens = chatTokens(candidate.getChatHit(), budget);
        } else if (candidate.getImpression() != null) {
            tokens = impressionTokens(candidate.getImpression(), candidate.getUsageHint(), budget);
        } else {
            tokens = 1;
        }
        return new RecallCandidate(
                candidate.getCandidateId(),
                candidate.getSource(),
                candidate.getScore(),
                tokens,
                candidate.getChatHit(),
                candidate.getImpression(),
                candidate.getDedupeKey(),
                candidate.getSourceEventIds(),
                candidate.getUsageHint());
    }
}