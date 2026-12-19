package mcbot.agent.provider;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.provider.domain.CompletionResult;
import mcbot.mcp.catalog.domain.ToolDefinition;

@RequiredArgsConstructor
final class OpenAiCompatClient implements ChatCompletionClient {

    private final ResolvedProvider resolved;
    private final ProviderHttpSupport request;

    @Override
    public CompletionResult complete(List<ChatMessage> messages, List<ToolDefinition> tools)
            throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("model", resolved.getModel());
        body.addProperty("stream", false);
        if (request.getSummaryTokens() != null) {
            String key = resolved.getProvider() == AgentProvider.OPENAI ? "max_completion_tokens" : "max_tokens";
            body.addProperty(key, request.getSummaryTokens());
        }
        JsonArray toolsJson = ProviderHttpSupport.openAiToolsJson(tools);
        if (toolsJson != null) {
            body.add("tools", toolsJson);
        }
        // DeepSeek requires all prior assistant metadata with tools. Restored history omits private reasoning.
        boolean dsThinking = resolved.getProvider() == AgentProvider.DS && resolved.isThinkingEnabled()
                && (toolsJson == null || messages == null || messages.stream().noneMatch(message ->
                    message != null && "assistant".equals(message.getRole()) && message.getReasoningContent() == null));
        var rows = ProviderHttpSupport.chatMessagesJson(messages, dsThinking);
        if (request.getImage() != null) {
            var blocks = ProviderHttpSupport.appendBlocks(rows, "user", "content");
            blocks.add(ProviderHttpSupport.textBlock(request.getImage().getCaption()));
            var url = new JsonObject();
            url.addProperty("url", "data:image/png;base64," + request.encodedImage());
            var block = new JsonObject();
            block.addProperty("type", "image_url");
            block.add("image_url", url);
            blocks.add(block);
        }
        body.add("messages", rows);
        if (resolved.getProvider() == AgentProvider.DS) {
            JsonObject thinking = new JsonObject();
            thinking.addProperty("type", dsThinking ? "enabled" : "disabled");
            body.add("thinking", thinking);
        } else if (resolved.getProvider() == AgentProvider.BAILIAN) {
            body.addProperty("enable_thinking", resolved.isThinkingEnabled());
        }
        String raw = request.postJson(
                URI.create(ProviderHttpUrls.openAiChatCompletionsUrl(resolved.getBaseUrl())),
                body,
                "Authorization",
                "Bearer " + resolved.getApiKey());
        JsonObject json = ProviderHttpSupport.parseJsonObject(raw);
        if (request.getSummaryTokens() != null && json.has("choices") && !json.getAsJsonArray("choices").isEmpty()) {
            request.checkSummaryStop(json.getAsJsonArray("choices").get(0).getAsJsonObject().get("finish_reason"));
        }
        return OpenAiCompletionParser.parseChatCompletion(json, resolved.getProvider().id());
    }
}
