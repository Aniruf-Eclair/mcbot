package mcbot.agent.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import mcbot.agent.catalog.domain.AgentProviderEdit;
import mcbot.agent.catalog.domain.AgentProviderView;
import mcbot.agent.catalog.domain.AgentSettingsParam;
import mcbot.agent.catalog.domain.AgentSettingsView;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiForm;
import mcbot.platform.ui.annotation.Ui;

/** One non-pausing editor per authorized menu session. All callbacks run on the client thread. */
@Ui(pause = false)
public final class AgentSettingsScreen extends UiForm {
    private final Map<String, AgentProviderEdit> drafts = new LinkedHashMap<>();
    private AgentSettingsView initial;
    private Consumer<AgentSettingsParam> sendSave;
    private String selected;
    private boolean thinkingOff;
    private boolean devPrompt;
    private boolean saving;
    private boolean closed;

    @Bind private String model;
    @Bind private String baseUrl;
    @Bind(password = true) private String replacementKey;

    public String deepSeek;
    public String qwen;
    public String claude;
    public String gemini;
    public String openAi;
    public String keyHint;
    public String thinkingLabel;
    public String devLabel;
    public String saveLabel = "应用";
    public String status = "应用后，下一次查询生效。";

    public static AgentSettingsScreen embedded(AgentSettingsView view, Consumer<AgentSettingsParam> sendSave) {
        var screen = new AgentSettingsScreen();
        screen.sendSave = sendSave;
        screen.loadBaseline(view);
        return screen;
    }

    private void loadBaseline(AgentSettingsView view) {
        initial = view;
        drafts.clear();
        thinkingOff = view.isThinkingOff();
        devPrompt = view.isDevPrompt();
        String active = view.getDefaultProvider();
        if (!view.getProviders().containsKey(active)) {
            active = AgentProvider.DS.id();
            status = "当前供应商不支持公屏，请另选供应商。";
        }
        load(active);
    }

    @Override public boolean isSaving() { return saving; }

    @Override
    public String summary() {
        if (closed) return "";
        String active = initial.getDefaultProvider();
        var slot = initial.getProviders().get(active);
        if (slot == null) return "请选择公屏模型供应商";
        String name = AgentProvider.fromId(active).map(AgentSettingsScreen::name).orElse("其他");
        return name + "    " + (slot.isHasKey() ? "已配置密钥" : "尚未配置密钥");
    }

    @Bind private void selectDs() { select(AgentProvider.DS); }
    @Bind private void selectQwen() { select(AgentProvider.BAILIAN); }
    @Bind private void selectClaude() { select(AgentProvider.CLAUDE); }
    @Bind private void selectGoogle() { select(AgentProvider.GOOGLE); }
    @Bind private void selectOpenAi() { select(AgentProvider.OPENAI); }

    private void select(AgentProvider provider) {
        if (closed || saving || provider.id().equals(selected)) return;
        remember();
        load(provider.id());
        status = "应用后，下一次查询生效。";
        syncInputsFromFields();
        refreshTemplates();
    }

    private void load(String id) {
        selected = id;
        AgentProviderView slot = initial.getProviders().get(selected);
        AgentProviderEdit draft = drafts.get(selected);
        model = draft == null ? slot.getModel() : draft.getModel();
        baseUrl = draft == null ? slot.getBaseUrl() : draft.getBaseUrl();
        replacementKey = draft == null ? "" : draft.getReplacementKey();
        keyHint = slot.isHasKey() ? "已配置，留空保留原密钥" : "尚未配置";
        deepSeek = label(AgentProvider.DS);
        qwen = label(AgentProvider.BAILIAN);
        claude = label(AgentProvider.CLAUDE);
        gemini = label(AgentProvider.GOOGLE);
        openAi = label(AgentProvider.OPENAI);
        switchLabels();
    }

    private String label(AgentProvider provider) {
        return (selected.equals(provider.id()) ? "> " : "") + name(provider);
    }

    private static String name(AgentProvider provider) {
        return switch (provider) {
            case DS -> "DeepSeek";
            case BAILIAN -> "千问";
            case CLAUDE -> "Claude";
            case GOOGLE -> "Gemini";
            case OPENAI -> "OpenAI";
            case CODEX -> "Codex";
        };
    }

    private void remember() {
        var slot = initial.getProviders().get(selected);
        if (model.equals(slot.getModel()) && baseUrl.equals(slot.getBaseUrl()) && replacementKey.isBlank()) {
            drafts.remove(selected);
        } else {
            drafts.put(selected, new AgentProviderEdit(model, baseUrl, replacementKey));
        }
    }

    @Bind
    private void toggleThinking() {
        if (saving || closed) return;
        thinkingOff = !thinkingOff;
        switchLabels();
        refreshTemplates();
    }

    @Bind
    private void toggleDevPrompt() {
        if (saving || closed) return;
        devPrompt = !devPrompt;
        status = "开发提示词仅在非公屏模式使用。";
        switchLabels();
        refreshTemplates();
    }

    private void switchLabels() {
        thinkingLabel = thinkingOff ? "思考  已关闭" : "思考  跟随模型";
        devLabel = devPrompt ? "非公屏开发提示词  开" : "非公屏开发提示词  关";
    }

    @Bind
    private void save() {
        if (saving || closed) return;
        remember();
        setSaving(true);
        status = "正在保存实例配置…";
        refreshTemplates();
        try {
            sendSave.accept(new AgentSettingsParam(selected, Map.copyOf(drafts), thinkingOff, devPrompt));
        } catch (RuntimeException failure) {
            saveFailed("发送失败，请稍后重试。");
        }
    }

    /** Only pass fixed, safe user-facing validation messages, never raw server exceptions. */
    public void saveFailed(String message) {
        if (closed || !saving) return;
        setSaving(false);
        status = message == null || message.isBlank() ? "保存失败，请重试。" : message;
        refreshTemplates();
    }

    private void setSaving(boolean busy) {
        saving = busy;
        saveLabel = busy ? "保存中…" : "应用";
        pane("model", true, !busy);
        pane("baseUrl", true, !busy);
        pane("replacementKey", true, !busy);
    }

    public void applied(AgentSettingsView fresh) {
        if (closed || !saving) return;
        setSaving(false);
        reset(fresh, "已应用，下一次查询生效。");
    }

    @Bind
    private void cancel() {
        if (closed || saving) return;
        reset(initial, "已撤销本页修改。");
    }

    private void reset(AgentSettingsView view, String message) {
        status = message;
        loadBaseline(view);
        syncInputsFromFields();
        refreshTemplates();
    }

    @Override
    protected void onClose() {
        if (closed) return;
        closed = true;
        saving = false;
        drafts.clear();
        replacementKey = "";
        baseUrl = "";
        model = "";
        initial = null;
        sendSave = null;
        syncInputsFromFields();
    }
}
