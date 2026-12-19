package mcbot.agent.provider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.ModelContextWindow;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.mcp.catalog.domain.ToolDefinition;

/** Resolves the catalog default provider and performs one model turn per loop iteration. */
public final class CatalogQueryModelClient implements QueryModelClient {

    private final AgentCatalogDocument catalog;
    private final ChatCompletions completions;

    public CatalogQueryModelClient(AgentCatalogDocument catalog) {
        this(catalog, new ChatCompletions());
    }

    public CatalogQueryModelClient(AgentCatalogDocument catalog, ChatCompletions completions) {
        this.catalog = catalog;
        this.completions = completions;
    }

    @Override
    public boolean supportsImageInput() {
        return ProviderResolver.resolve(catalog).isImageInputEnabled();
    }

    @Override
    public ModelTurn complete(String systemPrompt, List<ChatMessage> conversation,
                              List<ToolDefinition> tools, ModelImage image) throws IOException {
        return completions.complete(catalog, messages(systemPrompt, conversation), tools, null, image);
    }

    @Override
    public int contextWindowTokens() {
        return ModelContextWindow.tokensForSelection(AgentCatalogDocuments.selectedModel(catalog));
    }

    @Override
    public int inputBudget() {
        return completions.inputBudget(catalog);
    }

    /** Compression uses a shorter timeout and cannot change the public chat calibration. */
    @Override
    public ModelTurn completeSummary(String systemPrompt, List<ChatMessage> conversation) throws IOException {
        return completeSummary(systemPrompt, conversation, ChatLimits.MAX_SUMMARY_TOKENS);
    }

    @Override
    public ModelTurn completeSummary(String systemPrompt, List<ChatMessage> conversation, int maxTokens)
            throws IOException {
        int limit = Math.max(1, Math.min(maxTokens, ChatLimits.SUMMARY_TOKEN_CEILING));
        return completions.complete(catalog, messages(systemPrompt, conversation), List.of(), limit);
    }

    @Override
    public ModelTurn complete(String systemPrompt, List<ChatMessage> conversation) throws IOException {
        return complete(systemPrompt, conversation, null);
    }

    @Override
    public ModelTurn complete(
            String systemPrompt,
            List<ChatMessage> conversation,
            List<ToolDefinition> tools)
            throws IOException {
        return completions.complete(catalog, messages(systemPrompt, conversation), tools);
    }

    private static List<ChatMessage> messages(String systemPrompt, List<ChatMessage> conversation) {
        List<ChatMessage> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            ChatMessage system = new ChatMessage();
            system.setRole("system");
            system.setContent(systemPrompt);
            messages.add(system);
        }
        if (conversation != null) {
            messages.addAll(conversation);
        }
        return messages;
    }
}
