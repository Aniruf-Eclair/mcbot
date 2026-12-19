package mcbot.agent.catalog;

import java.util.Locale;
import java.util.Set;
import mcbot.agent.constant.QueryLimits;

/** Context capacities used when the provider does not return model metadata. */
public final class ModelContextWindow {
    private static final Set<String> QWEN_MILLION_TOKEN_MODELS = Set.of(
            "qwen4-max", "qwen4-max-preview", "qwen3.8-max", "qwen3.8-max-preview", "qwen3.8-flash",
            "qwen3.7-max", "qwen3.7-plus", "qwen3.7-flash", "qwen3.6-flash");

    private ModelContextWindow() {}

    public static int tokensForModel(String modelId) {
        String model = normalize(modelId);
        if (QWEN_MILLION_TOKEN_MODELS.contains(model)) return 1_000_000;
        if (model.equals("deepseek-v4") || model.startsWith("deepseek-v4-")
                || model.equals("deepseek-flash") || model.startsWith("deepseek-flash-")) return 1_048_576;
        if (model.equals("claude") || model.startsWith("claude-")) return 200_000;
        if (model.equals("gemini") || model.startsWith("gemini-")) return 1_048_576;
        return QueryLimits.UNKNOWN_MODEL_WINDOW_TOKENS;
    }

    public static int inputCapacity(String modelId, boolean bailianThinking) {
        int reserve = QueryLimits.RESERVED_OUTPUT_TOKENS;
        if (bailianThinking && normalize(modelId).equals("qwen3.8-flash")) {
            // Bailian reserves another 8,192 tokens for thinking on this model.
            reserve += 8_192;
        }
        return tokensForModel(modelId) - reserve;
    }

    private static String normalize(String modelId) {
        if (modelId == null) return "";
        String model = modelId.strip().toLowerCase(Locale.ROOT);
        int suffix = model.indexOf(':');
        return suffix < 0 ? model : model.substring(0, suffix);
    }

    public static int tokensForSelection(String selection) {
        return tokensForModel(selection.substring(selection.indexOf(':') + 1));
    }
}
