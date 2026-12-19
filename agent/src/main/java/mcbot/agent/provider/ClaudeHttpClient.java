package mcbot.agent.provider;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.CompletionResult;
import mcbot.mcp.catalog.domain.ToolDefinition;

@RequiredArgsConstructor
final class ClaudeHttpClient implements ChatCompletionClient {
    private final ResolvedProvider resolved;
    private final ProviderHttpSupport request;

    @Override
    public CompletionResult complete(List<ChatMessage> messages, List<ToolDefinition> tools) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("model", resolved.getModel());
        body.addProperty("max_tokens", request.getSummaryTokens() == null
                ? QueryLimits.RESERVED_OUTPUT_TOKENS : request.getSummaryTokens());
        var rows = messagesJson(body, messages);
        if (request.getImage() != null) {
            var blocks = ProviderHttpSupport.userBlocks(rows, "content");
            blocks.add(ProviderHttpSupport.textBlock(request.getImage().getCaption()));
            var source = new JsonObject();
            source.addProperty("type", "base64");
            source.addProperty("media_type", "image/png");
            source.addProperty("data", request.encodedImage());
            var block = new JsonObject();
            block.addProperty("type", "image");
            block.add("source", source);
            blocks.add(block);
        }
        body.add("messages", rows);
        JsonArray definitions = ProviderHttpSupport.definitions(tools, "input_schema");
        if (!definitions.isEmpty()) body.add("tools", definitions);

        String raw = request.postJson(
                URI.create(ProviderHttpUrls.claudeMessagesUrl(resolved.getBaseUrl())),
                body, "x-api-key", resolved.getApiKey(), "anthropic-version", "2023-06-01");
        JsonObject json = ProviderHttpSupport.parseJsonObject(raw);
        request.checkSummaryStop(json.get("stop_reason"));
        JsonArray content = json.getAsJsonArray("content");
        if (content == null || content.isEmpty()) throw AgentException.invalidArgument("Missing Claude content");
        CompletionResult result = new CompletionResult();
        result.setProviderId(resolved.getProvider().id());
        result.setUsage(ProviderUsage.claude(json));
        StringBuilder text = new StringBuilder();
        for (JsonElement element : content) {
            JsonObject block = element.getAsJsonObject();
            String type = block.get("type").getAsString();
            if ("text".equals(type)) {
                text.append(block.get("text").getAsString());
            } else if ("tool_use".equals(type)) {
                if (!block.has("id")) throw AgentException.invalidArgument("Missing Claude tool_use id");
                ProviderHttpSupport.addCall(result, block.get("id"), block.get("name"), block.get("input"));
            }
        }
        result.setText(text.toString());
        return result;
    }

    private static JsonArray messagesJson(JsonObject body, List<ChatMessage> messages) {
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
