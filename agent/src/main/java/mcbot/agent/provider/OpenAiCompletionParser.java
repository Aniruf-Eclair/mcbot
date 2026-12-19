package mcbot.agent.provider;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.CompletionResult;

final class OpenAiCompletionParser {

    private OpenAiCompletionParser() {}

    static CompletionResult parseChatCompletion(JsonObject json, String providerId) {
        CompletionResult result = new CompletionResult();
        result.setProviderId(providerId);
        JsonArray choices = json == null ? null : json.getAsJsonArray("choices");
        if (choices == null || choices.isEmpty()) {
            throw AgentException.invalidArgument("Missing chat completion choices");
        }
        result.setUsage(ProviderUsage.openAi(json));
        JsonObject message = choices.get(0).getAsJsonObject().getAsJsonObject("message");
        if (message == null) {
            throw AgentException.invalidArgument("Missing chat completion message");
        }
        JsonElement content = message.get("content");
        result.setText(content == null || content.isJsonNull() ? ""
                : content.isJsonPrimitive() ? content.getAsString() : content.toString());
        if ("ds".equals(providerId) && message.has("reasoning_content")
                && !message.get("reasoning_content").isJsonNull()) {
            result.setReasoningContent(message.get("reasoning_content").getAsString());
        }
        JsonElement calls = message.get("tool_calls");
        boolean nativeCalls = false;
        if (calls != null && !calls.isJsonNull()) {
            if (!calls.isJsonArray()) {
                throw AgentException.invalidArgument("Expected tool_calls array");
            }
            JsonArray nativeRows = calls.getAsJsonArray();
            if (!nativeRows.isEmpty()) {
                nativeCalls = true;
                for (JsonElement row : nativeRows) {
                    JsonObject entry = row.getAsJsonObject();
                    JsonObject function = entry.getAsJsonObject("function");
                    if (function == null) throw AgentException.invalidArgument("Missing tool function");
                    ProviderHttpSupport.addCall(result, entry.get("id"), function.get("name"), function.get("arguments"));
                }
            }
        }
        if (!nativeCalls) {
            ContentSuffixToolRequest.tryPromote(result);
        }
        return result;
    }
}
