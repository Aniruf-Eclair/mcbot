package mcbot.agent.provider;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.CompletionResult;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.provider.domain.TokenUsage;
import mcbot.agent.provider.enums.ProviderFailure;
import mcbot.mcp.catalog.domain.ToolDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** One reusable client per world. Each invocation captures its own provider, phase and HTTP status. */
public final class ChatCompletions {
    private static final Logger LOG = LoggerFactory.getLogger(ChatCompletions.class);
    private static final Pattern MODEL_ID = Pattern.compile(
            "(?i)(?:deepseek|qwen|gemini|claude|gpt|chatgpt|o)[0-9.]*"
            + "(?:-(?:v?[0-9.]+[a-z]?|chat|reasoner|flash|plus|max|pro|lite|preview|latest|mini|nano|sonnet|opus|haiku))*");
    private final HttpClient httpClient;
    private final Consumer<String> log;
    private final ModelBudget budget = new ModelBudget();

    public ChatCompletions() {
        this(HttpClient.newHttpClient());
    }

    public ChatCompletions(HttpClient httpClient) {
        this(httpClient, LOG::info);
    }

    ChatCompletions(HttpClient httpClient, Consumer<String> log) {
        this.httpClient = httpClient;
        this.log = log;
    }

    int inputBudget(AgentCatalogDocument catalog) {
        return budget.inputBudget(ProviderResolver.resolve(catalog));
    }

    public CompletionResult complete(AgentCatalogDocument catalog, List<ChatMessage> messages)
            throws IOException {
        return complete(catalog, messages, null);
    }

    public CompletionResult complete(
            AgentCatalogDocument catalog,
            List<ChatMessage> messages,
            List<ToolDefinition> tools)
            throws IOException {
        return complete(catalog, messages, tools, null);
    }

    CompletionResult complete(AgentCatalogDocument catalog, List<ChatMessage> messages,
                              List<ToolDefinition> tools, Integer summaryTokens) throws IOException {
        return complete(catalog, messages, tools, summaryTokens, null);
    }

    CompletionResult complete(AgentCatalogDocument catalog, List<ChatMessage> messages,
                              List<ToolDefinition> tools, Integer summaryTokens, ModelImage image) throws IOException {
        boolean summary = summaryTokens != null;
        var resolved = ProviderResolver.resolve(catalog);
        if (summary || !resolved.isImageInputEnabled()) image = null;
        int estimated = ConversationWindow.estimateTokens(messages, null, tools);
        int inputBudget = budget.inputBudget(resolved);
        if (image != null) {
            int cost = ModelImages.estimateTokens(image);
            if (cost > inputBudget - estimated) {
                throw AgentException.invalidArgument("Invalid image or model input budget exceeded");
            }
            estimated += cost;
        } else if (estimated > inputBudget) {
            throw AgentException.invalidArgument("Model input budget exceeded");
        }
        var request = new ProviderHttpSupport(httpClient, summaryTokens, image);
        var client = ProviderResolver.createClient(resolved, request);
        String id = UUID.randomUUID().toString();
        String fields = " request_id=" + id + " phase=" + (summary ? "summary" : "chat")
                + " provider=" + resolved.getProvider().id() + " model=" + modelLabel(resolved);
        log.accept("model_call" + fields + " messages=" + (messages == null ? 0 : messages.size())
                + " tools=" + (tools == null ? 0 : tools.size()) + " estimated_input_tokens=" + estimated
                + " input_budget=" + inputBudget);
        long start = System.nanoTime();
        CompletionResult result;
        try {
            result = client.complete(messages, tools);
        } catch (IOException | RuntimeException failure) {
            String reason = Thread.currentThread().isInterrupted() ? "INTERRUPTED"
                    : request.getStatus() != null && request.getStatus() / 100 == 2 ? "INVALID_RESPONSE"
                    : ProviderFailure.classify(resolved.getProvider(), failure).name();
            log.accept("model_return" + fields + timing(request, start) + " outcome=error reason=" + reason);
            throw failure;
        }
        result.setRequestId(id);
        if (!summary && image == null) budget.observe(resolved, estimated, result.getUsage());
        log.accept("model_return" + fields + timing(request, start) + " outcome=ok" + counts(result.getUsage()));
        return result;
    }

    private static String timing(ProviderHttpSupport request, long start) {
        return " ms=" + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
                + " http_status=" + value(request.getStatus());
    }

    private static String counts(TokenUsage usage) {
        return " input_tokens=" + value(usage.getInputTokens()) + " output_tokens=" + value(usage.getOutputTokens())
                + " total_tokens=" + value(usage.getTotalTokens()) + " reasoning_tokens=" + value(usage.getReasoningTokens())
                + " cache_read_tokens=" + value(usage.getCacheReadTokens())
                + " cache_write_tokens=" + value(usage.getCacheWriteTokens())
                + " cache_miss_tokens=" + value(usage.getCacheMissTokens());
    }

    private static String value(Integer count) {
        return count == null ? "unknown" : count.toString();
    }

    // The model field is editable and can contain arbitrary text, including a pasted URL or key.
    private static String modelLabel(ResolvedProvider resolved) {
        String model = resolved.getModel();
        if (model.length() <= 96 && MODEL_ID.matcher(model).matches() && !model.equals(resolved.getApiKey())) {
            return model;
        }
        return "custom-" + UUID.nameUUIDFromBytes(model.getBytes(StandardCharsets.UTF_8)).toString().substring(0, 8);
    }
}
