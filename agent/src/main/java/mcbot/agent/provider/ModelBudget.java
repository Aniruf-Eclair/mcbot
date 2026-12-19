package mcbot.agent.provider;

import java.util.LinkedHashMap;
import mcbot.agent.catalog.ModelContextWindow;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.provider.domain.TokenUsage;

/** Lives with one world's ChatCompletions. Keys contain no endpoint or credentials. */
final class ModelBudget {
    private final LinkedHashMap<String, Double> scales = new LinkedHashMap<>(16, .75f, true);

    synchronized int inputBudget(ResolvedProvider model) {
        int input = ModelContextWindow.inputCapacity(model.getModel(),
                model.getProvider() == AgentProvider.BAILIAN && model.isThinkingEnabled());
        return (int) (input / scales.getOrDefault(key(model), QueryLimits.INITIAL_INPUT_SCALE));
    }

    synchronized void observe(ResolvedProvider model, int estimated, TokenUsage usage) {
        if (estimated < QueryLimits.MIN_CALIBRATION_TOKENS || usage == null || usage.getInputTokens() == null) return;
        int actual = usage.getInputTokens();
        if (actual > ModelContextWindow.tokensForModel(model.getModel())
                || (usage.getTotalTokens() != null && usage.getTotalTokens() < actual)) return;
        double ratio = (double) actual / estimated;
        // Ignore broken metering. Smooth plausible samples with 10% slack, never borrowing
        // space from the reply reserve even when local estimates exceed actual usage.
        if (ratio < 0.2 || ratio > 4) return;
        double target = Math.max(1, Math.min(QueryLimits.MAX_INPUT_SCALE, ratio * 1.1));
        String key = key(model);
        double previous = scales.getOrDefault(key, QueryLimits.INITIAL_INPUT_SCALE);
        scales.put(key, previous + (target - previous) * 0.25);
        if (scales.size() > QueryLimits.MAX_CALIBRATED_MODELS) scales.remove(scales.keySet().iterator().next());
    }

    private static String key(ResolvedProvider model) {
        return model.getProvider().id() + ":" + model.getModel();
    }
}
