package mcbot.agent.provider;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.CompletionResult;
import mcbot.mcp.catalog.domain.ToolDefinition;

@RequiredArgsConstructor
final class GoogleHttpClient implements ChatCompletionClient {
    private final ResolvedProvider resolved;
    private final ProviderHttpSupport request;

    @Override
    public CompletionResult complete(List<ChatMessage> messages, List<ToolDefinition> tools) throws IOException {
        JsonObject body = new JsonObject();
        var rows = contentsJson(body, messages);
        if (request.getImage() != null) {
            var parts = ProviderHttpSupport.userBlocks(rows, "parts");
            parts.add(textPart(request.getImage().getCaption()));
            var data = new JsonObject();
            data.addProperty("mimeType", "image/png");
            data.addProperty("data", request.encodedImage());
            var part = new JsonObject();
            part.add("inlineData", data);
            parts.add(part);
        }
        body.add("contents", rows);
        if (request.getSummaryTokens() != null) {
            var config = new JsonObject();
            config.addProperty("maxOutputTokens", request.getSummaryTokens());
            body.add("generationConfig", config);
        }
        JsonArray definitions = ProviderHttpSupport.definitions(tools, "parametersJsonSchema");
        if (!definitions.isEmpty()) {
            JsonObject group = new JsonObject();
            group.add("functionDeclarations", definitions);
            JsonArray groups = new JsonArray();
            groups.add(group);
            body.add("tools", groups);
        }
        String raw = request.postJson(
                URI.create(ProviderHttpUrls.googleGenerateContentUrl(
                        resolved.getBaseUrl(), resolved.getModel())),
                body, "x-goog-api-key", resolved.getApiKey());
        JsonObject json = ProviderHttpSupport.parseJsonObject(raw);
        JsonArray candidates = json.getAsJsonArray("candidates");
        if (candidates == null || candidates.isEmpty()) throw AgentException.invalidArgument("Missing Gemini candidate");
        var candidate = candidates.get(0).getAsJsonObject();
        request.checkSummaryStop(candidate.get("finishReason"));
        JsonObject content = candidate.getAsJsonObject("content");
        JsonArray parts = content == null ? null : content.getAsJsonArray("parts");
        if (parts == null || parts.isEmpty()) throw AgentException.invalidArgument("Missing Gemini content");
        CompletionResult result = new CompletionResult();
        result.setProviderId(resolved.getProvider().id());
        result.setUsage(ProviderUsage.google(json));
        StringBuilder text = new StringBuilder();
        for (JsonElement element : parts) {
            JsonObject part = element.getAsJsonObject();
            if (part.has("thought") && part.get("thought").getAsBoolean()) continue;
            if (part.has("text")) text.append(part.get("text").getAsString());
            if (part.has("functionCall")) {
                JsonObject function = part.getAsJsonObject("functionCall");
                ToolCall call = ProviderHttpSupport.addCall(result, function.get("id"), function.get("name"),
                        function.has("args") ? function.get("args") : new JsonObject());
                if (part.has("thoughtSignature")) call.setThoughtSignature(part.get("thoughtSignature").getAsString());
            }
        }
        result.setText(text.toString());
        return result;
    }

    private static JsonArray contentsJson(JsonObject body, List<ChatMessage> messages) {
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
                if (call.getThoughtSignature() != null) part.addProperty("thoughtSignature", call.getThoughtSignature());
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
