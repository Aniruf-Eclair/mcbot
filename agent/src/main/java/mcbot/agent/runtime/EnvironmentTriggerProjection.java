package mcbot.agent.runtime;

import com.google.gson.JsonObject;
import java.util.Set;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.PublicChatSelfResult;
import mcbot.agent.runtime.domain.QueryTrigger;

/** Builds the detached, non-player transport message for one environment trigger. */
public final class EnvironmentTriggerProjection {
    private EnvironmentTriggerProjection() {}

    public static ChatMessage message(QueryTrigger trigger, PublicChatSelfResult self) {
        var row = new JsonObject();
        row.addProperty("kind", "environment_trigger");
        row.addProperty("trigger_id", trigger.getTriggerId());
        addText(row, "source_id", trigger.getSourceId());
        addText(row, "reason", trigger.getReason());
        addText(row, "subject", trigger.getSubject());
        addText(row, "task_id", trigger.getTaskId());
        row.addProperty("observed_tick", trigger.getObservedTick());
        if (trigger.getExpiresTick() > 0) row.addProperty("expires_tick", trigger.getExpiresTick());
        addText(row, "evidence", trigger.getEvidence());
        addText(row, "dimension_key", trigger.getDimensionKey());
        if (self != null) row.add("self", PublicChatProjection.selfBody(self));
        var message = new ChatMessage();
        message.setRole("user");
        message.setContent(row.toString());
        if (trigger.getTriggerId() != null && !trigger.getTriggerId().isBlank()) {
            message.setWireEventIds(Set.of(trigger.getTriggerId()));
        }
        return message;
    }

    private static void addText(JsonObject row, String key, String value) {
        if (value != null) row.addProperty(key, value);
    }
}
