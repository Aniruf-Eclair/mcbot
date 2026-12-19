package mcbot.agent.provider;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;

/** Builds Claude request fragments for provider wire tests without HTTP. */
final class ClaudeHttpClientTestSupport {
    private ClaudeHttpClientTestSupport() {}

    static JsonArray messages(JsonObject body, List<ChatMessage> messages) {
        JsonArray rows = new JsonArray();
        JsonArray results = null;
        StringBuilder system = new StringBuilder();
        for (ChatMessage message : messages) {
            String text = message.getContent() == null ? "" : message.getContent();
            if ("system".equals(message.getRole())) {
                if (!system.isEmpty()) system.append('\n');
                system.append(text);
                continue;
            }
            if ("tool".equals(message.getRole())) {
                if (results == null) results = ProviderHttpSupport.appendBlocks(rows, "user", "content");
                JsonObject result = new JsonObject();
                result.addProperty("type", "tool_result");
                result.addProperty("tool_use_id", message.getToolCallId());
                result.addProperty("content", text);
                if (message.isToolError()) result.addProperty("is_error", true);
                results.add(result);
                continue;
            }
            results = null;
            JsonArray blocks = ProviderHttpSupport.appendBlocks(rows, message.getRole(), "content");
            if (!text.isBlank()) blocks.add(ProviderHttpSupport.textBlock(text));
            if (message.getToolCalls() == null) continue;
            for (ToolCall call : message.getToolCalls()) {
                JsonObject block = new JsonObject();
                block.addProperty("type", "tool_use");
                block.addProperty("id", call.getId());
                block.addProperty("name", call.getName());
                block.add("input", ProviderHttpSupport.arguments(call));
                blocks.add(block);
            }
        }
        if (!system.isEmpty()) body.addProperty("system", system.toString());
        return rows;
    }
}