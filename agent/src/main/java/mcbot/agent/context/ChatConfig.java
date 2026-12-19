package mcbot.agent.context;

import static mcbot.agent.context.constant.ChatConfigKeys.*;

import java.util.List;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.exception.AgentException;
import mcbot.common.config.ConfigRegistry;
import mcbot.common.config.ConfigSnapshot;
import mcbot.common.config.domain.ConfigDefinition;
import mcbot.common.config.enums.ConfigApply;
import mcbot.common.config.enums.ConfigScope;

/** Context budgets are shared by projection, compaction and the settings editor. */
public final class ChatConfig {
    public static final ConfigRegistry REGISTRY = new ConfigRegistry(List.of(
            setting(TRIGGER_PERCENT, "压缩触发比例", "历史占用达到此比例时，可在空闲时压缩。", "%",
                    2, ChatLimits.PRIORITY_PERCENT - 1, ChatLimits.IDLE_PERCENT),
            setting(TARGET_PERCENT, "压缩目标占比", "压缩后期望保留的近期对话占比，需低于触发比例。", "%",
                    1, ChatLimits.PRIORITY_PERCENT - 2, ChatLimits.TARGET_PERCENT),
            setting(PROTECTED_TURNS, "保护轮数", "优先保留最近的完整对话轮数。", "轮",
                    1, ChatLimits.MAX_TURNS / 2, ChatLimits.PROTECTED_TURNS),
            setting(MIN_BATCH, "最小压缩批次", "保护轮数之外至少积累这么多轮才启动压缩。", "轮",
                    1, ChatLimits.MAX_TURNS - 1, ChatLimits.MIN_BATCH),
            setting(MAX_SUMMARY_TOKENS, "摘要 Token 上限", "每次生成摘要的最大长度，仍受模型预算限制。", "Token",
                    ChatLimits.MIN_SUMMARY_TOKENS, ChatLimits.SUMMARY_TOKEN_CEILING, ChatLimits.MAX_SUMMARY_TOKENS)));
    public static final ConfigSnapshot DEFAULTS = REGISTRY.defaults();

    private ChatConfig() {}

    private static ConfigDefinition setting(String key, String label, String description, String unit,
                                            int min, int max, int defaultValue) {
        return new ConfigDefinition(key, label, description, unit, min, max, defaultValue,
                ConfigScope.INSTANCE, ConfigApply.NEXT_QUERY, true);
    }

    public static void validate(ConfigSnapshot config) {
        if (!REGISTRY.definitions().equals(config.getDefinitions()))
            throw AgentException.invalidArgument("上下文配置定义已更改，请重新打开设置。");
        if (config.value(TARGET_PERCENT) >= config.value(TRIGGER_PERCENT))
            throw AgentException.invalidArgument("压缩目标占比必须小于压缩触发比例。");
        if (config.value(PROTECTED_TURNS) + config.value(MIN_BATCH) > ChatLimits.MAX_TURNS)
            throw AgentException.invalidArgument("保护轮数与最小压缩批次之和不能超过 " + ChatLimits.MAX_TURNS + " 轮。");
    }
}
