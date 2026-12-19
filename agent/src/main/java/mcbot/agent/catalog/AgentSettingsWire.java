package mcbot.agent.catalog;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.Arrays;
import java.util.List;
import mcbot.agent.catalog.domain.AgentPanelParam;
import mcbot.agent.catalog.domain.AgentPanelView;
import mcbot.agent.catalog.domain.AgentSettingsParam;
import mcbot.agent.catalog.domain.AgentSettingsView;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.exception.AgentException;
import mcbot.common.config.ConfigSnapshot;
import mcbot.common.exception.McbotException;

/** Only typed public views travel to the client. Model credentials only travel to the server. */
public final class AgentSettingsWire {
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    // Stable allowlist. Never serialize an exception or include user-supplied text in the response.
    private static final List<String> RESULTS = List.of("", "保存失败，请检查配置或重新打开控制面板。",
            "配置已更改，请重新打开设置。", "请为所选供应商填写 API 密钥。",
            "请填写有效的模型名称。", "请填写不含凭据或参数的 API 地址。",
            "修改 API 地址后请重新输入密钥。", "密钥不能使用掩码，保留原密钥请留空。",
            "配置字段过长或含有无效字符。", "配置项不存在或不可修改。",
            "压缩目标占比必须小于压缩触发比例。",
            "保护轮数与最小压缩批次之和不能超过 " + ChatLimits.MAX_TURNS + " 轮。");

    private AgentSettingsWire() {}

    public static int errorCode(RuntimeException error) {
        return error instanceof McbotException ? Math.max(1, RESULTS.indexOf(error.getMessage())) : 1;
    }

    public static String message(int code) {
        return RESULTS.get(code > 0 && code < RESULTS.size() ? code : 1);
    }

    static byte[] view(AgentSettingsView models, ConfigSnapshot context) {
        return JSON.toJson(new AgentPanelView(models, context == null ? null : context.getValues())).getBytes(UTF_8);
    }

    public static byte[] changes(AgentSettingsParam models) {
        return JSON.toJson(new AgentPanelParam(models, null)).getBytes(UTF_8);
    }

    public static byte[] changes(ConfigSnapshot context) {
        return JSON.toJson(new AgentPanelParam(null, context.getValues())).getBytes(UTF_8);
    }

    static AgentPanelParam readChanges(byte[] data) {
        var changes = JSON.fromJson(new String(data, UTF_8), AgentPanelParam.class);
        // We control both codecs. Reject extra fields, duplicate keys and Gson type coercions.
        if (changes == null || (changes.getModels() == null) == (changes.getContext() == null)
                || !Arrays.equals(data, JSON.toJson(changes).getBytes(UTF_8))) {
            throw AgentException.invalidArgument("配置内容不完整。");
        }
        var models = changes.getModels();
        if (models != null && (models.getProviders() == null
                || models.getProviders().size() >= AgentProvider.ordered().size())) {
            throw AgentException.invalidArgument("配置内容不完整。");
        }
        return changes;
    }

    public static AgentPanelView readView(byte[] data) {
        var view = JSON.fromJson(new String(data, UTF_8), AgentPanelView.class);
        if (view == null || (view.getModels() == null && view.getContext() == null)) {
            throw AgentException.invalidArgument("配置内容不完整。");
        }
        if (view.getModels() != null) {
            for (var provider : AgentProvider.ordered()) {
                if (provider == AgentProvider.CODEX) continue;
                var slot = view.getModels().getProviders().get(provider.id());
                if (slot == null || slot.getBaseUrl() == null || slot.getModel() == null) {
                    throw AgentException.invalidArgument("配置内容不完整。");
                }
            }
        }
        return view;
    }

    public static ConfigSnapshot context(AgentPanelView view) {
        var snapshot = ChatConfig.REGISTRY.snapshot(view.getContext());
        ChatConfig.validate(snapshot);
        return snapshot;
    }
}
