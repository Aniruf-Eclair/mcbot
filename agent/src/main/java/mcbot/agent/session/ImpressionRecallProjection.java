package mcbot.agent.session;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;

/**
 * Renders selected impressions into the shared {@code recalled_history} array. These rows are
 * narrative cues for the model — not tool instructions; honor {@code usage_mode} before acting on
 * world-state claims.
 */
public final class ImpressionRecallProjection {
    private ImpressionRecallProjection() {}

    public static JsonObject project(
            MemoryImpression impression,
            String runtimeUsageHint) {
        if (impression == null) return new JsonObject();
        var row = new JsonObject();
        row.addProperty("kind", "impression");
        row.addProperty("impression_id", impression.getImpressionId());
        if (impression.getText() != null && !impression.getText().isBlank()) {
            row.addProperty("quote", impression.getText());
        }
        if (impression.getContentKind() != null) {
            row.addProperty("content_kind", impression.getContentKind());
        }
        String mode = runtimeUsageHint;
        if (mode == null || mode.isBlank()) {
            if (impression.getUsageMode() != null) {
                mode = wireUsage(impression.getUsageMode());
            }
        }
        if (mode != null && !mode.isBlank()) {
            row.addProperty("usage_mode", mode);
        }
        var sources = sourcesSummary(impression);
        if (!sources.isEmpty()) row.add("sources", sources);
        return row;
    }

    private static JsonArray sourcesSummary(MemoryImpression impression) {
        var out = new JsonArray();
        if (impression.getSources() == null) return out;
        for (MemorySource source : impression.getSources()) {
            if (source == null || source.getKind() == null) continue;
            var row = new JsonObject();
            row.addProperty("kind", source.getKind().name().toLowerCase());
            if (source.getChat() != null && source.getChat().getEventId() != null) {
                row.addProperty("event_id", source.getChat().getEventId());
            }
            if (source.getAction() != null && source.getAction().getOutcomeEventId() != null) {
                row.addProperty("outcome_event_id", source.getAction().getOutcomeEventId());
            }
            out.add(row);
        }
        return out;
    }

    private static String wireUsage(mcbot.agent.memory.enums.UsageMode mode) {
        return switch (mode) {
            case FACT -> "fact";
            case CLUE -> "clue";
            case REQUIRES_VERIFICATION -> "requiresVerification";
        };
    }
}