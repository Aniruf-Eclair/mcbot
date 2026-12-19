package mcbot.agent.provider;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;

/** Builds Gemini request fragments for provider wire tests without HTTP. */
final class GoogleHttpClientTestSupport {
    private GoogleHttpClientTestSupport() {}

    static JsonArray contents(JsonObject body, List<ChatMessage> messages) {
        JsonArray rows = new JsonArray();
        JsonArray system = new JsonArray();
        JsonArray responses = null;
        for (ChatMessage message : messages) {
            String text = message.getContent() == null ? "" : message.getContent();
            if ("system".equals(message.getRole())) {
                system.add(textPart(text));
                continue;
            }
            if ("tool".equals(message.getRole())) {
                if (responses == null) responses = ProviderHttpSupport.appendBlocks(rows, "user", "parts");
                JsonObject output = new JsonObject();
                output.addProperty(message.isToolError() ? "error" : "output", text);
                JsonObject response = new JsonObject();
                response.addProperty("name", message.getName());
                response.addProperty("id", message.getToolCallId());
                response.add("response", output);
                JsonObject part = new JsonObject();
                part.add("functionResponse", response);
                responses.add(part);
                continue;
            }
            responses = null;
            String role = "assistant".equals(message.getRole()) ? "model" : "user";
            JsonArray parts = ProviderHttpSupport.appendBlocks(rows, role, "parts");
            if (!text.isBlank()) parts.add(textPart(text));
            if (message.getToolCalls() == null) continue;
            for (ToolCall call : message.getToolCalls()) {
                JsonObject function = new JsonObject();
                function.addProperty("id", call.getId());
                function.addProperty("name", call.getName());
                function.add("args", ProviderHttpSupport.arguments(call));
                JsonObject part = new JsonObject();
                part.add("functionCall", function);
                parts.add(part);
            }
        }
        if (!system.isEmpty()) {
            JsonObject instruction = new JsonObject();
            instruction.add("parts", system);
            body.add("systemInstruction", instruction);
        }
        return rows;
    }

    private static JsonObject textPart(String text) {
        JsonObject part = new JsonObject();
        part.addProperty("text", text);
        return part;
    }
}