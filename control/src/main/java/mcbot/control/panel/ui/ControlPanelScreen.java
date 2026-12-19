package mcbot.control.panel.ui;

import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import mcbot.common.config.ConfigSnapshot;
import mcbot.common.config.domain.ConfigDefinition;
import mcbot.common.exception.CommonException;
import mcbot.control.editor.ConfigDraft;
import mcbot.control.panel.domain.PublicLogView;
import mcbot.control.panel.enums.ControlPage;
import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiForm;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.annotation.Ui;
import mcbot.ui.input.UiNumberRow;

/** One non-pausing window. Switching pages only changes visible subtrees, never the active menu. */
@Ui(pause = false)
public final class ControlPanelScreen extends UiHost {
    private static final int PAGE_SIZE = 5;
    private final List<UiNumberRow> rows = Stream.generate(UiNumberRow::new).limit(PAGE_SIZE).toList();
    private UiForm models;
    private PublicLogPage logs;
    private ConfigDraft draft;
    private Consumer<ConfigSnapshot> sendContext;
    private Runnable sendReset;
    private Runnable onExit;
    private ControlPage page = ControlPage.OVERVIEW;
    private ControlPage lastAgentPage = ControlPage.MODELS;
    private int offset;
    private boolean saving;
    private boolean closed;

    @Bind private String search = "";
    public String modelSummary = "";
    public String configSummary = "";
    public String overviewLabel = "";
    public String agentLabel = "";
    public String logsLabel = "";
    public String modelLabel = "";
    public String contextLabel = "";
    public String scopeLabel = "";
    public String resetLabel = "";
    public String resultCount = "";
    public String status = "按 ? 查看参数说明，编辑后应用本页。";
    public String applyLabel = "应用";

    public static ControlPanelScreen show(UiForm models, ConfigSnapshot snapshot,
                                          Consumer<ConfigSnapshot> sendContext, Runnable onExit) {
        return show(models, snapshot, sendContext, null, onExit);
    }

    public static ControlPanelScreen show(UiForm models, ConfigSnapshot snapshot,
                                          Consumer<ConfigSnapshot> sendContext, Runnable sendReset, Runnable onExit) {
        return show(models, snapshot, sendContext, sendReset, null, null, onExit);
    }

    public static ControlPanelScreen show(UiForm models, ConfigSnapshot snapshot,
                                          Consumer<ConfigSnapshot> sendContext, Runnable sendReset,
                                          PublicLogView initialLogs, Consumer<PublicLogView> sendLogs, Runnable onExit) {
        return mcbot.platform.ui.Ui.show(ControlPanelScreen.class, panel -> {
            panel.models = models;
            panel.logs = new PublicLogPage(initialLogs, sendLogs);
            panel.draft = new ConfigDraft(snapshot);
            panel.sendContext = sendContext;
            panel.sendReset = sendReset;
            panel.onExit = onExit;
        });
    }

    @Override
    public UiHost slot(String id) {
        if ("models".equals(id)) return models;
        if ("logsPage".equals(id)) return logs;
        for (int i = 0; i < rows.size(); i++) {
            if (("row" + i).equals(id)) return rows.get(i);
        }
        return super.slot(id);
    }

    @Override protected void onOpen() { navigate(ControlPage.OVERVIEW); }
    @Bind private void overview() { navigate(ControlPage.OVERVIEW); }
    @Bind private void agent() { navigate(lastAgentPage); }
    @Bind private void publicLogs() { navigate(ControlPage.PUBLIC_LOGS); }
    @Bind private void modelTab() { navigate(ControlPage.MODELS); }
    @Bind private void contextTab() { navigate(ControlPage.CONTEXT); }
    @Bind private void editModels() { navigate(ControlPage.MODELS); }
    @Bind private void editContext() { navigate(ControlPage.CONTEXT); }

    private boolean busy() {
        return closed || saving || models.isSaving() || logs.isSaving();
    }

    private void navigate(ControlPage target) {
        if (busy()) return;
        page = target;
        boolean home = page == ControlPage.OVERVIEW;
        boolean logging = page == ControlPage.PUBLIC_LOGS;
        boolean agentPage = !home && !logging;
        boolean model = page == ControlPage.MODELS;
        boolean confirm = page == ControlPage.RESET_CONTEXT;
        if (agentPage && !confirm) lastAgentPage = page;
        scopeLabel = switch (page) {
            case PUBLIC_LOGS -> "仅当前存档    应用后立即生效";
            case RESET_CONTEXT -> "仅当前存档    确认后立即生效";
            default -> "实例级配置    应用后，下一次查询生效";
        };
        resetLabel = "确认初始化";
        overviewLabel = home ? "> 概览" : "概览";
        agentLabel = agentPage ? "> Agent" : "Agent";
        logsLabel = logging ? "> 公屏日志" : "公屏日志";
        modelLabel = model ? "> 模型配置" : "模型配置";
        contextLabel = model ? "上下文" : "> 上下文";
        pane("overviewPage", home, home);
        pane("logsTitle", logging, logging);
        pane("logsPage", logging, logging);
        logs.select(logging);
        pane("tabs", agentPage, agentPage);
        pane("models", model, model);
        pane("contextPage", page == ControlPage.CONTEXT, page == ControlPage.CONTEXT);
        pane("resetContext", sendReset != null, sendReset != null);
        pane("confirmPage", confirm, confirm);
        if (home) {
            modelSummary = models.summary();
            var entries = draft.search("");
            long custom = entries.stream().filter(e -> draft.current(e) != e.getDefaultValue()).count();
            configSummary = entries.size() + " 个参数    " + custom + " 项使用自定义值";
        }
        if (page == ControlPage.CONTEXT) renderRows();
        refreshTemplates();
    }

    private boolean editing() {
        return !closed && !saving && page == ControlPage.CONTEXT;
    }

    @Bind private void resetContext() {
        if (editing() && sendReset != null) navigate(ControlPage.RESET_CONTEXT);
    }

    @Bind private void cancelReset() {
        if (page == ControlPage.RESET_CONTEXT) navigate(ControlPage.CONTEXT);
    }

    @Bind private void confirmReset() {
        if (closed || saving || page != ControlPage.RESET_CONTEXT || sendReset == null) return;
        saving = true;
        resetLabel = "正在初始化…";
        pane("confirmPage", true, false);
        refreshTemplates();
        try {
            sendReset.run();
        } catch (RuntimeException failure) {
            resetFinished(false);
        }
    }

    public boolean isResetting() {
        return !closed && saving && page == ControlPage.RESET_CONTEXT;
    }

    public void resetFinished(boolean success) {
        if (!isResetting()) return;
        saving = false;
        status = success ? "当前存档已开启新对话，旧记录仅作归档。" : "初始化失败，请稍后重试。";
        navigate(ControlPage.CONTEXT);
    }

    @Override
    protected void onInputChanged(String id) {
        if (!editing()) return;
        offset = 0;
        renderRows();
    }

    @Bind private void clearSearch() {
        if (!editing()) return;
        search = "";
        syncInputsFromFields();
        onInputChanged("search");
        refreshTemplates();
    }

    @Bind private void previous() { changeOffset(offset - PAGE_SIZE); }
    @Bind private void next() { changeOffset(offset + PAGE_SIZE); }

    private void changeOffset(int nextOffset) {
        if (!editing() || nextOffset < 0 || nextOffset >= draft.search(search).size()) return;
        offset = nextOffset;
        renderRows();
        refreshTemplates();
    }

    private void renderRows() {
        List<ConfigDefinition> results = draft.search(search);
        if (offset >= results.size()) offset = 0;
        resultCount = results.size() > PAGE_SIZE
                ? (1 + offset / PAGE_SIZE) + " / " + ((results.size() + PAGE_SIZE - 1) / PAGE_SIZE)
                : results.size() + " 项";
        pane("previous", results.size() > PAGE_SIZE, offset > 0);
        pane("next", results.size() > PAGE_SIZE, offset + PAGE_SIZE < results.size());
        pane("empty", results.isEmpty(), false);
        for (int i = 0; i < rows.size(); i++) {
            boolean visible = offset + i < results.size();
            pane("row" + i, visible, visible);
            if (!visible) continue;
            var entry = results.get(offset + i);
            String detail = "范围 " + entry.getMin() + "–" + entry.getMax()
                    + "    当前 " + draft.current(entry) + "    默认 " + entry.getDefaultValue();
            rows.get(i).bind(entry.getLabel() + (entry.isEditable() ? "" : "  (只读)"),
                    detail, entry.getUnit(), draft.text(entry), entry.getDefaultValue(),
                    entry.isEditable() ? text -> edit(entry, text) : null,
                    () -> feedback(entry.getKey() + "    " + entry.getDescription()));
        }
    }

    private void edit(ConfigDefinition entry, String text) {
        if (!editing()) return;
        draft.edit(entry, text);
        try {
            draft.snapshot();
            feedback(draft.changeCount() == 0 ? "没有待应用的修改。" : draft.changeCount() + " 项待应用。");
        } catch (CommonException invalid) {
            feedback(invalid.getMessage());
        }
    }

    @Bind private void cancelContext() {
        if (!editing()) return;
        draft.cancel();
        renderRows();
        feedback("已撤销本页修改。");
    }

    @Bind private void defaults() {
        if (!editing()) return;
        draft.defaults();
        renderRows();
        feedback("本页所有可编辑参数已恢复默认，应用后生效。");
    }

    @Bind private void apply() {
        if (!editing()) return;
        ConfigSnapshot snapshot;
        try {
            snapshot = draft.snapshot();
        } catch (CommonException invalid) {
            feedback(invalid.getMessage());
            return;
        }
        if (draft.changeCount() == 0) {
            feedback("没有待应用的修改。");
            return;
        }
        setSaving(true);
        feedback("正在保存实例配置…");
        try {
            sendContext.accept(snapshot);
        } catch (RuntimeException failure) {
            saveFailed("发送失败，请稍后重试。");
        }
    }

    private void setSaving(boolean busy) {
        saving = busy;
        applyLabel = busy ? "保存中…" : "应用";
        pane("contextPage", true, !busy);
    }

    private void feedback(String message) {
        status = message;
        refreshTemplates();
    }

    public void applied(ConfigSnapshot fresh) {
        if (closed || !saving || page != ControlPage.CONTEXT) return;
        draft = new ConfigDraft(fresh);
        setSaving(false);
        renderRows();
        feedback("已应用，下一次查询生效。");
    }

    public boolean isSavingLogs() {
        return logs.isSaving();
    }

    public void logsApplied(PublicLogView fresh) {
        logs.applied(fresh);
    }

    /** The loader supplies only user-facing messages, never exception or request details. */
    public void saveFailed(String message) {
        if (logs.isSaving()) {
            logs.saveFailed(message);
            return;
        }
        if (closed || !saving || page != ControlPage.CONTEXT) return;
        setSaving(false);
        feedback(message == null || message.isBlank() ? "保存失败，请重试。" : message);
    }

    @Bind private void back() {
        if (!busy()) close();
    }

    @Override
    protected void onClose() {
        if (closed) return;
        closed = true;
        logs.discard();
        sendContext = null;
        sendReset = null;
        Runnable exit = onExit;
        onExit = null;
        exit.run();
    }
}
