package mcbot.agent.provider.port;

import java.io.IOException;
import java.util.List;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.mcp.catalog.domain.ToolDefinition;

/** Model turn for the synchronous query loop (stubbed in tests). */
public interface QueryModelClient {
    ModelTurn complete(String systemPrompt, List<ChatMessage> conversation) throws IOException;

    default boolean supportsImageInput() {
        return false;
    }

    /** Optional input for this request only. Callers must retain the full text when images are disabled. */
    default ModelTurn complete(String systemPrompt, List<ChatMessage> conversation,
                               List<ToolDefinition> tools, ModelImage image) throws IOException {
        return complete(systemPrompt, conversation, tools);
    }

    default int contextWindowTokens() {
        return QueryLimits.UNKNOWN_MODEL_WINDOW_TOKENS;
    }

    default int inputBudget() {
        return (int) ((contextWindowTokens() - QueryLimits.RESERVED_OUTPUT_TOKENS) / QueryLimits.INITIAL_INPUT_SCALE);
    }

    default ModelTurn completeSummary(String systemPrompt, List<ChatMessage> conversation, int maxTokens)
            throws IOException {
        return completeSummary(systemPrompt, conversation);
    }

    default ModelTurn completeSummary(String systemPrompt, List<ChatMessage> conversation) throws IOException {
        return complete(systemPrompt, conversation, List.of());
    }

    default ModelTurn complete(
            String systemPrompt,
            List<ChatMessage> conversation,
            List<ToolDefinition> tools)
            throws IOException {
        return complete(systemPrompt, conversation);
    }
}
