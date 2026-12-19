package mcbot.agent.catalog;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import mcbot.agent.catalog.constant.AgentSettingsLimits;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.domain.AgentCatalogProviderSlot;
import mcbot.agent.catalog.domain.AgentProviderEdit;
import mcbot.agent.catalog.domain.AgentProviderView;
import mcbot.agent.catalog.domain.AgentSettingsParam;
import mcbot.agent.catalog.domain.AgentSettingsView;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.agent.exception.AgentException;

/**
 * One server-side edit, scoped to an authorized viewer. Open and save off the tick thread.
 * Never serialize the session or its original snapshot.
 */
public final class AgentSettingsSession {
    private final AgentCatalogMapper mapper;
    private final AgentCatalogDocument original;
    private boolean saved;

    public AgentSettingsSession(AgentCatalogMapper mapper) {
        this(mapper, mapper.load());
    }

    private AgentSettingsSession(AgentCatalogMapper mapper, AgentCatalogDocument original) {
        this.mapper = mapper;
        this.original = original;
    }

    String selectedModel() {
        return AgentCatalogDocuments.selectedModel(original);
    }

    public AgentSettingsView view() {
        Map<String, AgentProviderView> views = new LinkedHashMap<>();
        for (AgentProvider provider : AgentProvider.ordered()) {
            if (provider == AgentProvider.CODEX) continue;
            var slot = AgentCatalogDocuments.provider(original, provider);
            String url = slot.getBase_url().strip();
            String model = slot.getModel().strip();
            String key = slot.getApi_key().strip();
            boolean hasKey = !key.isEmpty() && !AgentCatalogMerge.isMaskedSecret(key);
            views.put(provider.id(), new AgentProviderView(
                    validModel(model) && !containsSecret(model, key) ? model : "",
                    validUrl(url) && !containsSecret(url, key) ? url : "", hasKey));
        }
        return new AgentSettingsView(original.getDefaultProvider(), views,
                original.isMinecraftThinkingOff(), original.isMinecraftDevPrompt());
    }

    public void save(AgentSettingsParam changes) {
        save(changes, () -> true);
    }

    /** A network edit can be retired while waiting for the catalog lock. The guard reads no game state. */
    public synchronized AgentSettingsSession save(AgentSettingsParam changes, BooleanSupplier active) {
        if (saved) throw AgentException.invalidArgument("配置已经保存，请重新打开设置。");
        if (changes == null || changes.getProviders() == null) {
            throw AgentException.invalidArgument("配置内容不完整。");
        }
        var selected = provider(changes.getDefaultProvider());
        var updates = new EnumMap<AgentProvider, AgentCatalogProviderSlot>(AgentProvider.class);
        for (var entry : changes.getProviders().entrySet()) {
            var provider = provider(entry.getKey());
            if (updates.containsKey(provider)) throw AgentException.invalidArgument("供应商重复。");
            var before = AgentCatalogDocuments.provider(original, provider);
            updates.put(provider, patch(before, entry.getValue()));
        }
        var overlay = AgentCatalogDocuments.of(selected.id(), updates,
                changes.isThinkingOff(), changes.isDevPrompt(), original.getUpdatedAt());
        var merged = AgentCatalogMerge.mergeSave(original, overlay);
        validateSelected(AgentCatalogDocuments.provider(merged, selected));
        var committed = mapper.mergeAndSave(overlay, original, active);
        saved = true;
        // Rebase on this exact write. A second load could silently accept someone else's changes.
        return new AgentSettingsSession(mapper, committed);
    }

    private static AgentProvider provider(String id) {
        return AgentProvider.fromId(id).filter(name -> name != AgentProvider.CODEX)
                .orElseThrow(() -> AgentException.invalidArgument("请选择可用的模型供应商。"));
    }

    private static AgentCatalogProviderSlot patch(AgentCatalogProviderSlot before, AgentProviderEdit edit) {
        if (edit == null) throw AgentException.invalidArgument("供应商配置不完整。");
        var model = clean(edit.getModel(), AgentSettingsLimits.MODEL);
        var url = clean(edit.getBaseUrl(), AgentSettingsLimits.BASE_URL);
        var key = clean(edit.getReplacementKey(), AgentSettingsLimits.API_KEY);
        if (AgentCatalogMerge.isMaskedSecret(key)) {
            throw AgentException.invalidArgument("密钥不能使用掩码，保留原密钥请留空。");
        }
        if (!url.isEmpty() && !validUrl(url)) throw AgentException.invalidArgument("请填写不含凭据或参数的 API 地址。");
        if (!url.isEmpty() && !url.equals(before.getBase_url().strip())
                && !before.getApi_key().isBlank() && key.isEmpty()) {
            throw AgentException.invalidArgument("修改 API 地址后请重新输入密钥。");
        }
        // The editor has no image toggle. Never transfer an opt-in to a different model or endpoint.
        boolean sameModel = (model.isEmpty() || model.equals(before.getModel().strip()))
                && (url.isEmpty() || url.equals(before.getBase_url().strip()));
        return AgentCatalogDocuments.slot(key, url, model, before.isSupports_thinking(),
                before.isSupports_thinking_effort(), sameModel && before.isSupports_image_input());
    }

    private static void validateSelected(AgentCatalogProviderSlot slot) {
        String key = slot.getApi_key().strip();
        if (key.isEmpty() || AgentCatalogMerge.isMaskedSecret(key)) {
            throw AgentException.invalidArgument("请为所选供应商填写 API 密钥。");
        }
        String url = slot.getBase_url().strip();
        if (!validUrl(url) || containsSecret(url, key)) {
            throw AgentException.invalidArgument("请填写不含凭据或参数的 API 地址。");
        }
        String model = slot.getModel().strip();
        if (!validModel(model) || containsSecret(model, key)) {
            throw AgentException.invalidArgument("请填写有效的模型名称。");
        }
    }

    private static boolean validUrl(String url) {
        if (url.isEmpty() || url.length() > AgentSettingsLimits.BASE_URL) return false;
        try {
            URI uri = new URI(url);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getRawUserInfo() == null
                    && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && uri.getPort() != 0 && uri.getPort() <= 65535;
        } catch (URISyntaxException ignored) {
            return false;
        }
    }

    private static boolean containsSecret(String value, String key) {
        return !key.isEmpty() && value.contains(key);
    }

    private static boolean validModel(String model) {
        return !model.isEmpty() && model.length() <= AgentSettingsLimits.MODEL
                && model.chars().noneMatch(Character::isISOControl);
    }

    private static String clean(String input, int limit) {
        if (input == null) return "";
        if (input.length() > limit || input.chars().anyMatch(Character::isISOControl)) {
            throw AgentException.invalidArgument("配置字段过长或含有无效字符。");
        }
        return input.strip();
    }
}
