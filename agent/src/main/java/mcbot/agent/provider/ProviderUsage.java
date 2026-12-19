package mcbot.agent.provider;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import mcbot.agent.provider.domain.TokenUsage;

/** Usage metadata is optional. A malformed counter must never discard an answer. */
final class ProviderUsage {
    private ProviderUsage() {}

    static TokenUsage openAi(JsonObject response) {
        var usage = object(response, "usage");
        var result = new TokenUsage();
        Integer hit = count(usage, "prompt_cache_hit_tokens");
        if (hit == null) hit = count(object(usage, "prompt_tokens_details"), "cached_tokens");
        Integer miss = count(usage, "prompt_cache_miss_tokens");
        Integer input = count(usage, "prompt_tokens");
        if (input == null) input = add(hit, miss);
        // DeepSeek reports hits twice. The prompt total already includes them.
        if (input != null && hit != null && hit > input) hit = null;
        if (input != null && miss != null && miss > input) miss = null;
        if (input != null && hit != null) miss = input - hit;
        result.setInputTokens(input);
        result.setCacheReadTokens(hit);
        result.setCacheMissTokens(miss);
        result.setOutputTokens(count(usage, "completion_tokens"));
        result.setReasoningTokens(count(object(usage, "completion_tokens_details"), "reasoning_tokens"));
        result.setTotalTokens(count(usage, "total_tokens"));
        if (result.getTotalTokens() == null) result.setTotalTokens(add(input, result.getOutputTokens()));
        return result;
    }

    static TokenUsage claude(JsonObject response) {
        var usage = object(response, "usage");
        var result = new TokenUsage();
        Integer input = count(usage, "input_tokens");
        result.setCacheReadTokens(count(usage, "cache_read_input_tokens"));
        result.setCacheWriteTokens(count(usage, "cache_creation_input_tokens"));
        // Claude's input_tokens counts only the uncached suffix. Explicit bad components
        // invalidate this sample, whereas older responses may omit both optional fields.
        if (usage.has("cache_read_input_tokens")) input = add(input, result.getCacheReadTokens());
        if (usage.has("cache_creation_input_tokens")) input = add(input, result.getCacheWriteTokens());
        result.setInputTokens(input);
        result.setOutputTokens(count(usage, "output_tokens"));
        result.setTotalTokens(add(input, result.getOutputTokens()));
        return result;
    }

    static TokenUsage google(JsonObject response) {
        var usage = object(response, "usageMetadata");
        var result = new TokenUsage();
        result.setInputTokens(count(usage, "promptTokenCount"));
        result.setCacheReadTokens(count(usage, "cachedContentTokenCount"));
        if (result.getCacheReadTokens() != null && result.getInputTokens() != null
                && result.getCacheReadTokens() > result.getInputTokens()) result.setCacheReadTokens(null);
        result.setOutputTokens(count(usage, "candidatesTokenCount"));
        result.setReasoningTokens(count(usage, "thoughtsTokenCount"));
        // The provider total can include thoughts and tool-use prompts.
        result.setTotalTokens(count(usage, "totalTokenCount"));
        return result;
    }

    private static JsonObject object(JsonObject parent, String key) {
        JsonElement node = parent.get(key);
        return node != null && node.isJsonObject() ? node.getAsJsonObject() : new JsonObject();
    }

    private static Integer count(JsonObject object, String key) {
        JsonElement node = object.get(key);
        if (node == null || !node.isJsonPrimitive() || !node.getAsJsonPrimitive().isNumber()) return null;
        try {
            int count = Integer.parseInt(node.getAsString());
            return count >= 0 ? count : null;
        } catch (NumberFormatException malformed) {
            return null;
        }
    }

    private static Integer add(Integer left, Integer right) {
        if (left == null || right == null || right > Integer.MAX_VALUE - left) return null;
        return left + right;
    }
}
