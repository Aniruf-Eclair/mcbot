package mcbot.control.panel.ui;

import java.util.function.Consumer;
import mcbot.control.panel.domain.PublicLogView;
import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.annotation.Ui;

/** The panel owns navigation. This slot owns only the current save's public log draft. */
@Ui(pause = false)
public final class PublicLogPage extends UiHost {
    private PublicLogView initial;
    private PublicLogView draft;
    private Consumer<PublicLogView> send;
    private boolean selected;
    private boolean saving;

    public String enabledLabel = "";
    public String errorsOnlyLabel = "";
    public String toolCallsLabel = "";
    public String agentErrorsLabel = "";
    public String toolHint = "";
    public String applyLabel = "应用";
    public String status = "当前存档的所有玩家共享这些设置。";

    PublicLogPage(PublicLogView initial, Consumer<PublicLogView> send) {
        this.initial = draft = initial;
        this.send = send;
        if (initial == null) status = "无法读取当前存档的公屏设置，请重新打开控制面板。";
        else if (send == null) status = "当前存档的公屏设置只读。";
    }

    void select(boolean selected) {
        this.selected = selected;
        if (selected) render();
    }

    boolean isSaving() {
        return saving;
    }

    private boolean editable() {
        return selected && !saving && send != null && draft != null;
    }

    @Bind private void toggleEnabled() {
        if (editable()) edit(draft.withEnabled(!draft.isEnabled()));
    }

    @Bind private void toggleErrorsOnly() {
        if (editable() && draft.isEnabled()) edit(draft.withErrorsOnly(!draft.isErrorsOnly()));
    }

    @Bind private void toggleToolCalls() {
        if (editable() && draft.isEnabled()) edit(draft.withToolCalls(!draft.isToolCalls()));
    }

    @Bind private void toggleAgentErrors() {
        if (editable()) edit(draft.withAgentErrors(!draft.isAgentErrors()));
    }

    private void edit(PublicLogView next) {
        draft = next;
        status = draft.equals(initial) ? "没有待应用的修改。" : "有待应用的修改。";
        render();
    }

    @Bind private void cancelLogs() {
        if (!editable()) return;
        draft = initial;
        status = "已撤销本页修改。";
        render();
    }

    @Bind private void applyLogs() {
        if (!editable() || draft.equals(initial)) return;
        saving = true;
        status = "正在保存公屏设置…";
        render();
        try {
            send.accept(draft);
        } catch (RuntimeException failure) {
            saveFailed("发送失败，请稍后重试。");
        }
    }

    void applied(PublicLogView fresh) {
        if (!saving) return;
        if (fresh == null) {
            saveFailed(null);
            return;
        }
        saving = false;
        initial = draft = fresh;
        status = "已应用，当前存档的公屏设置已生效。";
        render();
    }

    void saveFailed(String message) {
        if (!saving) return;
        saving = false;
        status = message == null || message.isBlank() ? "保存失败，请重试。" : message;
        render();
    }

    private void render() {
        boolean edit = editable();
        boolean filters = edit && draft.isEnabled();
        boolean changed = edit && !draft.equals(initial);
        pane("toggleEnabled", true, edit);
        pane("toggleErrorsOnly", true, filters);
        pane("toggleToolCalls", true, filters);
        pane("toggleAgentErrors", true, edit);
        pane("cancelLogs", true, changed);
        pane("applyLogs", true, changed);
        applyLabel = saving ? "保存中…" : "应用";
        if (draft == null) {
            enabledLabel = errorsOnlyLabel = toolCallsLabel = agentErrorsLabel = "不可用";
            toolHint = "";
        } else {
            enabledLabel = draft.isEnabled() ? "开" : "关";
            errorsOnlyLabel = draft.isErrorsOnly() ? "开" : "关";
            toolCallsLabel = draft.isToolCalls() ? "开" : "关";
            agentErrorsLabel = draft.isAgentErrors() ? "开" : "关";
            toolHint = !draft.isEnabled() || !draft.isToolCalls()
                    ? "同时打开 MOD 日志与工具动作调用，公屏才会显示 MCP 调用记录。"
                    : draft.isErrorsOnly() ? "公屏只显示失败的 MCP 工具调用。" : "公屏会显示成功和失败的 MCP 工具调用。";
        }
        refreshTemplates();
    }

    void discard() {
        selected = false;
        saving = false;
        send = null;
    }
}
