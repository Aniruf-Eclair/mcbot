package mcbot.control.panel.ui;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import mcbot.common.config.ConfigRegistry;
import mcbot.common.config.ConfigSnapshot;
import mcbot.common.config.domain.ConfigDefinition;
import mcbot.common.config.enums.ConfigApply;
import mcbot.common.config.enums.ConfigScope;
import mcbot.control.panel.domain.PublicLogView;
import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiClientPort;
import mcbot.platform.ui.UiForm;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.UiPlatforms;
import mcbot.platform.ui.UiResourceNames;
import mcbot.platform.ui.UiTemplateContext;
import mcbot.platform.ui.annotation.Ui;
import mcbot.ui.input.UiNumberRow;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.w3c.dom.Element;

public class ControlPanelScreenTest {
    private final List<ConfigSnapshot> sent = new ArrayList<>();
    private final List<PublicLogView> logsSent = new ArrayList<>();
    private final Client client = new Client();
    private final Models models = new Models();
    private ControlPanelScreen panel;
    private int exits;
    private int resets;

    @Before public void prepare() {
        UiPlatforms.install(client);
        open(List.of(entry("first", "触发比例"), entry("second", "目标比例"),
                entry("keep", "保护轮数"), entry("batch", "最小批次"), entry("tokens", "摘要上限")));
    }

    private void open(List<ConfigDefinition> definitions) {
        var snapshot = new ConfigRegistry(definitions).snapshot(Map.of("first", 60));
        panel = ControlPanelScreen.show(models, snapshot, sent::add, () -> resets++,
                new PublicLogView(false, false, false, false), logsSent::add, () -> exits++);
    }

    private static ConfigDefinition entry(String key, String label) {
        return new ConfigDefinition(key, label, "介绍" + key, "%", 1, 100, 40,
                ConfigScope.INSTANCE, ConfigApply.NEXT_QUERY, true);
    }

    @After public void cleanUp() { UiPlatforms.clear(); }

    @Test public void agentErrorsAreIndependentAndDisablingModLogsRetainsFilters() throws Exception {
        press(panel, "publicLogs");
        var logs = (PublicLogPage) panel.slot("logsPage");
        assertTrue(client.shown("logsPage"));
        assertFalse(client.shown("tabs"));
        assertFalse(client.shown("models"));
        assertTrue(panel.scopeLabel.contains("仅当前存档"));
        assertEquals("关", logs.agentErrorsLabel);
        assertTrue(client.enabled.get("toggleAgentErrors"));
        assertFalse(client.enabled.get("toggleErrorsOnly"));
        assertFalse(client.enabled.get("toggleToolCalls"));
        press(logs, "toggleErrorsOnly");
        press(logs, "toggleToolCalls");
        press(logs, "applyLogs");
        assertTrue(logsSent.isEmpty());
        press(logs, "toggleAgentErrors");
        press(logs, "applyLogs");
        assertEquals(List.of(new PublicLogView(false, false, false, true)), logsSent);
        panel.logsApplied(logsSent.get(0));
        assertTrue(logs.status.contains("已生效"));
        press(logs, "toggleEnabled");
        assertTrue(client.enabled.get("toggleToolCalls"));
        press(logs, "toggleToolCalls");
        assertTrue(logs.toolHint.contains("成功和失败"));
        press(logs, "toggleErrorsOnly");
        assertTrue(logs.toolHint.contains("只显示失败"));
        press(logs, "toggleEnabled");
        press(logs, "toggleAgentErrors");
        press(logs, "applyLogs");
        assertEquals(new PublicLogView(false, true, true, false), logsSent.get(1));
        panel.logsApplied(logsSent.get(1));
        press(logs, "toggleEnabled");
        assertEquals("开", logs.errorsOnlyLabel);
        assertEquals("开", logs.toolCallsLabel);
        press(logs, "toggleErrorsOnly");
        press(logs, "applyLogs");
        assertEquals(new PublicLogView(true, false, true, false), logsSent.get(2));
    }

    @Test public void logsSaveGuardsNavigationAndKeepsSeparateDraftsOnFailure() throws Exception {
        var logs = (PublicLogPage) panel.slot("logsPage");
        press(panel, "editContext");
        type(row(0), "value", "71");
        press(panel, "publicLogs");
        press(logs, "toggleEnabled");
        press(panel, "agent");
        assertTrue(client.shown("contextPage"));
        assertFalse(client.shown("logsPage"));
        press(logs, "applyLogs");
        assertTrue(logsSent.isEmpty());
        assertEquals("71", field(row(0), "value"));
        press(panel, "publicLogs");
        assertEquals("开", logs.enabledLabel);
        press(logs, "applyLogs");
        assertTrue(panel.isSavingLogs());
        assertFalse(client.enabled.get("toggleAgentErrors"));
        press(logs, "applyLogs");
        press(logs, "cancelLogs");
        press(logs, "toggleAgentErrors");
        press(panel, "back");
        press(panel, "contextTab");
        panel.applied(null);
        panel.resetFinished(true);
        assertEquals(0, exits);
        assertTrue(client.shown("logsPage"));
        assertEquals(1, logsSent.size());
        panel.saveFailed("配置已更新");
        assertEquals("配置已更新", logs.status);
        assertTrue(client.enabled.get("applyLogs"));
        press(logs, "applyLogs");
        assertEquals(logsSent.get(0), logsSent.get(1));
        var saved = new PublicLogView(true, true, false, false);
        panel.logsApplied(saved);
        press(logs, "toggleEnabled");
        press(logs, "cancelLogs");
        assertEquals("开", logs.enabledLabel);
        assertEquals("开", logs.errorsOnlyLabel);
        assertFalse(client.enabled.get("applyLogs"));
        press(panel, "agent");
        assertEquals("71", field(row(0), "value"));
        assertEquals(0, resets);
        assertTrue(sent.isEmpty());
        assertEquals(1, client.opens);
    }

    @Test public void readOnlyAndClosedPanelsIgnoreChangesAndLateReplies() throws Exception {
        var snapshot = new ConfigRegistry(List.of(entry("first", "触发比例"))).snapshot(Map.of());
        var saved = new PublicLogView(true, false, true, true);
        var readOnly = ControlPanelScreen.show(models, snapshot, sent::add, null, saved, null, () -> {});
        press(readOnly, "publicLogs");
        var logs = (PublicLogPage) readOnly.slot("logsPage");
        assertTrue(logs.status.contains("只读"));
        assertFalse(client.enabled.get("toggleAgentErrors"));
        assertFalse(client.enabled.get("toggleErrorsOnly"));
        press(logs, "toggleAgentErrors");
        assertEquals("开", logs.agentErrorsLabel);
        press(readOnly, "back");

        press(panel, "publicLogs");
        logs = (PublicLogPage) panel.slot("logsPage");
        press(logs, "toggleEnabled");
        press(logs, "applyLogs");
        panel.logsApplied(null);
        assertTrue(logs.status.contains("失败"));
        assertTrue(client.enabled.get("applyLogs"));
        press(logs, "applyLogs");
        panel.fireOnClose();
        panel.logsApplied(saved);
        panel.saveFailed("late");
        assertFalse(panel.isSavingLogs());
        assertEquals("关", logs.agentErrorsLabel);
        assertFalse(logs.status.contains("已生效"));
        assertFalse(logs.status.contains("late"));
    }

    @Test public void missingLogPortAndTransportFailureDoNotDisableOtherPages() throws Exception {
        var snapshot = new ConfigRegistry(List.of(entry("first", "触发比例"))).snapshot(Map.of());
        panel = ControlPanelScreen.show(models, snapshot, sent::add, () -> {});
        press(panel, "publicLogs");
        var logs = (PublicLogPage) panel.slot("logsPage");
        assertEquals("不可用", logs.agentErrorsLabel);
        assertFalse(client.enabled.get("toggleAgentErrors"));
        press(logs, "toggleAgentErrors");
        press(logs, "applyLogs");
        assertFalse(panel.isSavingLogs());
        press(panel, "agent");
        assertTrue(client.shown("models"));

        panel = ControlPanelScreen.show(models, snapshot, sent::add, null,
                new PublicLogView(false, false, false, true), value -> {
                    logsSent.add(value);
                    throw new RuntimeException("private transport details");
                }, () -> {});
        press(panel, "publicLogs");
        logs = (PublicLogPage) panel.slot("logsPage");
        press(logs, "toggleAgentErrors");
        press(logs, "applyLogs");
        assertFalse(panel.isSavingLogs());
        assertEquals("关", logs.agentErrorsLabel);
        assertTrue(logs.status.contains("失败"));
        assertFalse(logs.status.contains("private"));
        panel.fireOnClose();
        press(logs, "applyLogs");
        assertEquals(1, logsSent.size());
    }

    @Test public void resetNeedsSeparateConfirmationAndNeverAppliesOrDiscardsDraft() throws Exception {
        press(panel, "editContext");
        type(row(0), "value", "75");
        press(panel, "confirmReset");
        press(panel, "resetContext");
        assertTrue(client.shown("confirmPage"));
        assertFalse(client.shown("contextPage"));
        assertTrue(panel.scopeLabel.contains("当前存档"));
        press(panel, "apply");
        press(panel, "cancelContext");
        press(panel, "cancelReset");
        assertEquals("75", field(row(0), "value"));
        press(panel, "resetContext");
        press(panel, "overview");
        press(panel, "agent");
        assertTrue(client.shown("contextPage"));
        assertFalse(client.shown("confirmPage"));
        press(panel, "confirmReset");
        assertEquals(0, resets);
        for (boolean success : List.of(false, true)) {
            press(panel, "resetContext");
            press(panel, "confirmReset");
            assertTrue(panel.isResetting());
            assertFalse(client.enabled.get("confirmPage"));
            press(panel, "confirmReset");
            press(panel, "modelTab");
            press(panel, "back");
            press(panel, "cancelReset");
            panel.applied(null);
            panel.saveFailed("unrelated");
            assertTrue(panel.isResetting());
            assertTrue(client.shown("confirmPage"));
            panel.resetFinished(success);
            assertFalse(panel.isResetting());
            assertTrue(client.shown("contextPage"));
            assertTrue(panel.status.contains(success ? "新对话" : "失败"));
            assertEquals("75", field(row(0), "value"));
            assertTrue(row(0).detail.contains("当前 60"));
        }
        assertEquals(0, exits);
        assertEquals(1, client.opens);
        assertEquals(2, resets);
        assertTrue(sent.isEmpty());
        press(panel, "apply");
        assertEquals(75, sent.get(0).value("first"));
        panel.resetFinished(false);
        panel.applied(sent.get(0));
        assertTrue(panel.status.contains("下一次查询"));
    }

    @Test public void leavingConfirmationDoesNotResetAndOldHostCannotSend() throws Exception {
        press(panel, "editContext");
        press(panel, "resetContext");
        press(panel, "back");
        press(panel, "confirmReset");
        assertEquals(0, resets);
        assertEquals(1, exits);
        assertTrue(sent.isEmpty());
    }

    @Test public void transportFailureAllowsRetryAndKeepsInvalidDraft() throws Exception {
        var snapshot = new ConfigRegistry(List.of(entry("first", "触发比例"))).snapshot(Map.of());
        panel = ControlPanelScreen.show(models, snapshot, sent::add, () -> { throw new RuntimeException(); }, () -> {});
        press(panel, "editContext");
        type(row(0), "value", "-");
        press(panel, "resetContext");
        press(panel, "confirmReset");
        assertFalse(panel.isResetting());
        assertTrue(panel.status.contains("失败"));
        assertEquals("-", field(row(0), "value"));
        assertTrue(client.enabled.get("contextPage"));
        assertTrue(sent.isEmpty());
    }

    @Test public void switchesInPlaceAndPreservesDraftAcrossSearchRetryAndReapply() throws Exception {
        assertTrue(client.shown("overviewPage"));
        assertFalse(client.shown("contextPage"));
        assertSame(models, panel.slot("models"));
        assertTrue(panel.configSummary.contains("1 项"));
        assertEquals("模型已设置", panel.modelSummary);
        press(panel, "agent");
        assertTrue(client.shown("models"));
        models.busy = true;
        press(panel, "contextTab");
        press(panel, "back");
        assertTrue(client.shown("models"));
        assertEquals(0, exits);
        models.busy = false;
        press(panel, "contextTab");
        assertEquals("5 项", panel.resultCount);
        assertFalse(client.shown("previous"));
        assertFalse(client.shown("next"));
        assertEquals("触发比例", row(0).label);
        assertTrue(row(0).detail.contains("当前 60"));
        assertEquals("60", field(row(0), "value"));
        type(row(0), "value", "72");
        type(panel, "search", "目标");
        assertEquals("目标比例", row(0).label);
        assertFalse(client.shown("row1"));
        type(row(0), "value", "25");
        press(panel, "modelTab");
        press(panel, "contextTab");
        assertEquals("25", field(row(0), "value"));
        type(panel, "search", "FIRST");
        assertEquals("72", field(row(0), "value"));
        press(panel, "apply");
        assertFalse(client.enabled.get("contextPage"));
        press(panel, "apply");
        press(panel, "cancelContext");
        press(panel, "overview");
        assertFalse(client.shown("overviewPage"));
        assertEquals(1, sent.size());
        assertEquals(72, sent.get(0).value("first"));
        assertEquals(25, sent.get(0).value("second"));
        panel.saveFailed("保存冲突");
        assertEquals("保存冲突", panel.status);
        assertTrue(client.enabled.get("contextPage"));
        press(panel, "apply");
        assertEquals(sent.get(0), sent.get(1));
        panel.applied(sent.get(1));
        assertTrue(panel.status.contains("下一次查询"));
        assertTrue(row(0).detail.contains("当前 72"));
        type(row(0), "value", "65");
        press(panel, "cancelContext");
        assertEquals("72", field(row(0), "value"));
        type(row(0), "value", "73");
        press(panel, "apply");
        panel.applied(sent.get(2));
        assertEquals(73, sent.get(2).value("first"));
        press(panel, "overview");
        assertTrue(panel.configSummary.contains("2 项"));
        press(panel, "agent");
        assertTrue(client.shown("contextPage"));
        assertEquals(1, client.opens);
        assertEquals(0, exits);
        press(panel, "back");
        panel.fireOnClose();
        assertEquals(1, exits);
    }

    @Test public void invalidHiddenDraftBlocksApplyAndDefaultsAffectFilteredOutRows() throws Exception {
        press(panel, "editContext");
        for (String bad : List.of("", "101", "-", "99999999999", "abc")) {
            type(row(0), "value", bad);
            press(panel, "apply");
            assertTrue(panel.status.contains("触发比例"));
            assertTrue(sent.isEmpty());
        }
        type(panel, "search", "不存在");
        assertTrue(client.shown("empty"));
        press(panel, "apply");
        assertTrue(sent.isEmpty());
        press(panel, "clearSearch");
        assertEquals("abc", field(row(0), "value"));
        press(row(0), "restore");
        assertEquals("40", field(row(0), "value"));
        press(row(0), "help");
        assertTrue(panel.status.contains("介绍first"));
        press(panel, "cancelContext");
        assertEquals("60", field(row(0), "value"));
        type(panel, "search", "目标");
        type(row(0), "value", "22");
        press(panel, "defaults");
        press(panel, "apply");
        assertEquals(40, sent.get(0).value("first"));
        assertEquals(40, sent.get(0).value("second"));
        panel.fireOnClose();
        panel.saveFailed("late");
        assertFalse(panel.status.contains("late"));
    }

    @Test public void pagesArbitraryDefinitionsAndProtectsReadOnlyRows() throws Exception {
        open(List.of(entry("first", "参数甲"), entry("b", "参数乙"), entry("c", "参数丙"), entry("d", "参数丁"),
                entry("e", "参数戊"), new ConfigDefinition("locked", "锁定", "只读", "", 1, 10, 2,
                        ConfigScope.INSTANCE, ConfigApply.NEXT_QUERY, false)));
        press(panel, "editContext");
        type(row(0), "value", "71");
        assertTrue(client.shown("next"));
        assertFalse(client.enabled.get("previous"));
        press(panel, "next");
        assertEquals("2 / 2", panel.resultCount);
        assertTrue(row(0).label.contains("只读"));
        assertFalse(client.enabled.get("value"));
        assertFalse(client.enabled.get("restore"));
        press(row(0), "restore");
        press(panel, "previous");
        assertEquals("71", field(row(0), "value"));
        press(panel, "apply");
        assertEquals(2, sent.get(0).value("locked"));
    }

    @Test public void panelAndRowResourcesMatchBindingsAndStayInsideTheirParent() throws Exception {
        var root = checkXml(panel);
        var row = checkXml(row(0));
        var logs = checkXml(panel.slot("logsPage"));
        assertEquals("520 316", root.getAttribute("size"));
        var bounds = new HashMap<String, java.awt.Rectangle>();
        var buttons = root.getElementsByTagName("button");
        for (int i = 0; i < buttons.getLength(); i++) {
            var button = (Element) buttons.item(i);
            bounds.put(button.getAttribute("id"), boundsOf(button));
        }
        for (String id : List.of("defaults", "cancelContext", "apply", "confirmReset", "cancelReset")) {
            assertFalse(id, bounds.get("resetContext").intersects(bounds.get(id)));
        }
        assertFalse(bounds.get("cancelReset").intersects(bounds.get("confirmReset")));
        assertFalse(bounds.get("agent").intersects(bounds.get("publicLogs")));
        assertEquals(7, root.getElementsByTagName("slot").getLength());
        var slots = root.getElementsByTagName("slot");
        for (int i = 0; i < slots.getLength(); i++) {
            var slot = (Element) slots.item(i);
            UiHost child = panel.slot(slot.getAttribute("id"));
            assertEquals(child instanceof UiNumberRow ? row.getAttribute("size") : "414 248", slot.getAttribute("size"));
        }
        assertEquals("414 248", logs.getAttribute("size"));
        var controls = new ArrayList<java.awt.Rectangle>();
        var elements = logs.getElementsByTagName("*");
        for (int i = 0; i < elements.getLength(); i++) {
            var element = (Element) elements.item(i);
            if (element.getTagName().equals("gradient")) continue;
            var rect = boundsOf(element);
            assertFalse(element.getAttribute("id"), controls.stream().anyMatch(rect::intersects));
            controls.add(rect);
        }
    }

    private static java.awt.Rectangle boundsOf(Element element) {
        var pos = element.getAttribute("pos").split(" ");
        var size = element.getAttribute("size").split(" ");
        return new java.awt.Rectangle(Integer.parseInt(pos[0]), Integer.parseInt(pos[1]),
                Integer.parseInt(size[0]), Integer.parseInt(size[1]));
    }

    private Element checkXml(UiHost host) throws Exception {
        Class<?> type = host.getClass();
        Ui ui = type.getAnnotation(Ui.class);
        String path = "/assets/mcbot/gui/" + UiResourceNames.xmlFileName(type, ui);
        Element window;
        try (var in = type.getResourceAsStream(path)) {
            assertNotNull(path, in);
            window = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in).getDocumentElement();
        }
        assertFalse(ui.pause());
        assertEquals("false", window.getAttribute("pause"));
        assertEquals("FIT_GUI", window.getAttribute("type"));
        var bindings = new HashMap<String, String>();
        var ids = new HashSet<String>();
        var fields = UiTemplateContext.templateFieldsFromHost(host).keySet();
        var items = window.getElementsByTagName("*");
        var placeholder = Pattern.compile("\\{(\\w+)\\}");
        for (int i = 0; i < items.getLength(); i++) {
            var element = (Element) items.item(i);
            String id = element.getAttribute("id");
            if (!id.isBlank()) assertTrue(id, ids.add(id));
            if ("input".equals(element.getTagName()) || "button".equals(element.getTagName()))
                bindings.put(id, element.getTagName());
            var matcher = placeholder.matcher(element.getAttribute("text") + element.getAttribute("label"));
            while (matcher.find()) assertTrue(matcher.group(1), fields.contains(matcher.group(1)));
            var parent = (Element) element.getParentNode();
            for (int axis = 0; axis < 2; axis++) {
                int position = Integer.parseInt(element.getAttribute("pos").split(" ")[axis]);
                int size = Integer.parseInt(element.getAttribute("size").split(" ")[axis]);
                int bound = Integer.parseInt(parent.getAttribute("size").split(" ")[axis]);
                assertTrue(id, position >= 0 && size > 0 && position + size <= bound);
            }
        }
        for (var field : type.getDeclaredFields()) {
            if (field.isAnnotationPresent(Bind.class)) assertEquals("input", bindings.remove(field.getName()));
        }
        for (var method : type.getDeclaredMethods()) {
            if (method.isAnnotationPresent(Bind.class)) assertEquals("button", bindings.remove(method.getName()));
        }
        assertTrue(bindings.toString(), bindings.isEmpty());
        return window;
    }

    private UiNumberRow row(int index) { return (UiNumberRow) panel.slot("row" + index); }

    private static String field(UiHost host, String name) throws Exception {
        var field = host.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return (String) field.get(host);
    }

    private static void type(UiHost host, String name, String text) throws Exception {
        var field = host.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(host, text);
        host.fireInputChanged(name);
    }

    private static void press(UiHost host, String name) throws Exception {
        var method = host.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(host);
    }

    private static final class Models extends UiForm {
        private boolean busy;
        @Override public boolean isSaving() { return busy; }
        @Override public String summary() { return "模型已设置"; }
    }

    private static final class Client implements UiClientPort {
        private final Map<String, Boolean> visible = new HashMap<>();
        private final Map<String, Boolean> enabled = new HashMap<>();
        private int opens;
        boolean shown(String id) { return visible.get(id); }
        @Override public <H extends UiHost> H show(Class<H> hostClass, Consumer<H> setup) {
            opens++;
            H host = hostClass.cast(new ControlPanelScreen());
            setup.accept(host);
            host.fireOnOpen();
            return host;
        }
        @Override public void setPaneState(UiHost host, String id, boolean visible, boolean enabled) {
            this.visible.put(id, visible);
            this.enabled.put(id, enabled);
        }
        @Override public void close(UiHost host) { host.fireOnClose(); }
        @Override public void refreshTemplates(UiHost host) {}
        @Override public void syncInputsFromFields(UiHost host) {}
        @Override public void registerComponent(Class<? extends UiHost> type) {}
        @Override public void ensureInitialized() {}
    }
}
