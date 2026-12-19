package mcbot.agent.context;

import static mcbot.agent.context.constant.ChatLimits.RECALL_ITEMS;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.context.domain.RecallParam;

/** Meter the exact escaped envelope. Omit an optional brief before dropping a whole citation. */
public final class RecallProjection {
    private RecallProjection() {}

    public static String render(RecallParam request,
            List<RecallHit> hits) {
        var out = new JsonArray();
        for (var hit : hits) {
            var row = project(hit);
            out.add(row);
            if (!fits(request, out)) {
                if (row.remove("summary") == null || !fits(request, out)) out.remove(out.size() - 1);
            }
            if (out.size() == RECALL_ITEMS) break;
        }
        return out.size() == 0 ? "" : out.toString();
    }

    private static boolean fits(RecallParam request, JsonArray out) {
        int cost = request.getEstimate().applyAsInt(out.toString());
        return cost > 0 && cost <= request.getMaxTokens();
    }

    public static JsonObject projectHit(RecallHit hit) {
        return project(hit);
    }

    private static JsonObject project(RecallHit hit) {
        var turn = hit.getTurn();
        var item = hit.getItem();
        String id = hit.getArchiveId();
        if (item == null) {
            var actions = PublicChatProjection.historyActions(turn);
            actions.addProperty("archive_id", id);
            return actions;
        }
        var player = turn.getPlayer();
        boolean assistant = "assistant".equals(item.getSource());
        var line = assistant ? turn.getAssistant() : player;
        String brief = hit.getSummary();
        var row = new JsonObject();
        row.addProperty("archive_id", id);
        row.addProperty("message_id", line.getUuid());
        row.addProperty("time", line.getRecordedAt());
        row.addProperty("source", item.getSource());
        if (assistant) row.addProperty("player_message_id", player.getUuid());
        row.addProperty(assistant ? "to_player" : "sender", player.getSender());
        if (turn.isSilent()) row.addProperty("assistant_silent", true);
        row.addProperty("kind", item.getKind());
        if (item.getSubject() != null) row.addProperty("subject", item.getSubject());
        row.addProperty("quote", item.getQuote());
        PublicChatActions.project(row, turn);
        if (brief != null) row.addProperty("summary", brief);
        return row;
    }
}
