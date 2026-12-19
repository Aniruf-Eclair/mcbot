package mcbot.agent.catalog;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class ModelContextWindowTest extends AgentTest {
    @Test
    public void recognizesModelFamiliesAndExactQwenNames() {
        for (String model : List.of("qwen4-max", "qwen4-max-preview", "qwen3.8-max", "qwen3.8-max-preview",
                "qwen3.8-flash", "qwen3.7-max", "qwen3.7-plus", "qwen3.7-flash", "qwen3.6-flash")) {
            assertEquals(1_000_000, ModelContextWindow.tokensForModel(model));
        }
        assertEquals(1_000_000, ModelContextWindow.tokensForSelection("bailian: QWEN3.8-FLASH:thinking "));
        assertEquals(1_048_576, ModelContextWindow.tokensForModel("deepseek-v4-pro"));
        assertEquals(1_048_576, ModelContextWindow.tokensForModel("deepseek-flash"));
        assertEquals(1_048_576, ModelContextWindow.tokensForModel("gemini-2.5-pro"));
        assertEquals(200_000, ModelContextWindow.tokensForModel("claude-sonnet-4-5"));
        for (String unknown : List.of("", "qwen-turbo", "qwen3.8-flash-custom", "deepseek-chat", "custom")) {
            assertEquals(128_000, ModelContextWindow.tokensForModel(unknown));
        }
    }
}
