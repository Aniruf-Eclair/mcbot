package mcbot.agent.provider;

import java.io.IOException;
import java.util.List;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.provider.domain.CompletionResult;
import mcbot.mcp.catalog.domain.ToolDefinition;

/** One-shot chat completion for a resolved catalog provider slot. */
public interface ChatCompletionClient {

    CompletionResult complete(List<ChatMessage> messages, List<ToolDefinition> tools) throws IOException;
}