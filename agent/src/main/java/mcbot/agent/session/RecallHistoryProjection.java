package mcbot.agent.session;

import static mcbot.agent.context.constant.ChatLimits.RECALL_ITEMS;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import mcbot.agent.context.RecallProjection;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.memory.domain.RecallCandidate;
import mcbot.agent.memory.domain.RecallSelection;

/** Merges chat recall hits and impression cues into one {@code recalled_history} JSON array. */
public final class RecallHistoryProjection {
    private RecallHistoryProjection() {}

    public static String render(
            RecallParam request,
            RecallSelection selection) {
        if (selection == null || selection.getSelected().isEmpty()) return "";
        var out = new JsonArray();
        for (RecallCandidate candidate : selection.getSelected()) {
            JsonObject row = row(candidate);
            if (row == null || row.size() == 0) continue;
            out.add(row);
            if (!fits(request, out)) {
                if (row.has("summary") && row.remove("summary") != null && fits(request, out)) continue;
                out.remove(out.size() - 1);
            }
            if (out.size() == RECALL_ITEMS) break;
        }
        return out.size() == 0 ? "" : out.toString();
    }

    private static JsonObject row(RecallCandidate candidate) {
        if (candidate.getChatHit() != null) {
            return RecallProjection.projectHit(candidate.getChatHit());
        }
        if (candidate.getImpression() != null) {
            return ImpressionRecallProjection.project(
                    candidate.getImpression(), candidate.getUsageHint());
        }
        return null;
    }

    private static boolean fits(RecallParam request, JsonArray out) {
        int cost = request.getEstimate().applyAsInt(out.toString());
        return cost > 0 && cost <= request.getMaxTokens();
    }

}