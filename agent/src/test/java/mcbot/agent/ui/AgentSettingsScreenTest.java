package mcbot.agent.ui;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import mcbot.agent.catalog.AgentSettingsSession;
import mcbot.agent.catalog.constant.AgentSettingsLimits;
import mcbot.agent.catalog.domain.AgentProviderView;
import mcbot.agent.catalog.domain.AgentSettingsParam;
import mcbot.agent.catalog.domain.AgentSettingsView;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiClientPort;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.UiPlatforms;
import mcbot.platform.ui.UiResourceNames;
import mcbot.platform.ui.UiTemplateContext;
import mcbot.platform.ui.annotation.Ui;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.w3c.dom.Element;

public class AgentSettingsScreenTest extends AgentTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private final List<AgentSettingsParam> requests = new ArrayList<>();
    private AgentSettingsScreen screen;
    private AgentSettingsView initial;

    @Before public void prepare() {
        UiPlatforms.install(new Client());
        Map<String, AgentProviderView> slots = new HashMap<>();
        for (String id : List.of("ds", "bailian", "google", "claude", "openai")) {
            slots.put(id, new AgentProviderView(id + "-1", "https://example.com", true));
        }
        initial = new AgentSettingsView("ds", slots, false, false);
        screen = AgentSettingsScreen.embedded(initial, requests::add);
    }

    @After public void cleanUp() {
        UiPlatforms.clear();
    }

    @Test
    public void keepsPerProviderDraftsPrivateAndAppliesOnceAfterRetry() throws Exception {
        assertEquals("ds-1", input("model"));
        type("model", "new-ds");
        type("replacementKey", "private-value");
        assertFalse(UiTemplateContext.templateFieldsFromHost(screen).toString().contains("private-value"));
        press("selectQwen");
        assertEquals("bailian-1", input("model"));
        assertEquals("", input("replacementKey"));
        type("model", "new-qwen");
        press("selectDs");
        assertEquals("new-ds", input("model"));
        assertEquals("private-value", input("replacementKey"));
        press("selectQwen");
        press("toggleThinking");
        press("toggleDevPrompt");
        assertTrue(screen.devLabel.contains("非公屏"));
        press("save");
        press("save");
        press("selectDs");
        assertEquals(1, requests.size());
        assertTrue(screen.status.contains("保存"));
        var first = requests.get(0);
        assertEquals("bailian", first.getDefaultProvider());
        assertEquals(Set.of("ds", "bailian"), first.getProviders().keySet());
        assertEquals("new-qwen", first.getProviders().get("bailian").getModel());
        assertEquals("", first.getProviders().get("bailian").getReplacementKey());
        assertEquals("private-value", first.getProviders().get("ds").getReplacementKey());
        assertTrue(first.isThinkingOff());
        assertTrue(first.isDevPrompt());
        screen.saveFailed("请重新输入密钥。");
        assertEquals("请重新输入密钥。", screen.status);
        assertFalse(screen.isSaving());
        press("selectDs");
        type("replacementKey", "corrected");
        press("save");
        assertEquals("corrected", requests.get(1).getProviders().get("ds").getReplacementKey());
        screen.applied(initial);
        screen.applied(new AgentSettingsView("bailian", initial.getProviders(), false, false));
        assertEquals("ds-1", input("model"));
        assertFalse(screen.isSaving());
        assertEquals("", input("replacementKey"));
    }

    @Test
    public void cancelAndRemovalDiscardSecretsAndIgnoreLateReplies() throws Exception {
        type("replacementKey", "discard");
        press("cancel");
        assertTrue(requests.isEmpty());
        assertEquals("", input("replacementKey"));
        assertFalse(screen.isSaving());
        press("save");
        assertTrue(requests.get(0).getProviders().isEmpty());
        screen.fireOnClose();
        screen.saveFailed("late");
        screen.applied(initial);
        assertFalse(screen.status.contains("late"));
        assertEquals("", screen.summary());
    }

    @Test
    public void freshInstanceCanFillAndSaveEachHttpProvider() throws Exception {
        var mapper = new AgentCatalogMapper(temp.getRoot().toPath());
        mapper.initializeIfMissing();
        var session = new AgentSettingsSession(mapper);
        screen = AgentSettingsScreen.embedded(session.view(), session::save);
        for (String button : List.of("selectDs", "selectClaude", "selectGoogle", "selectOpenAi", "selectQwen")) {
            press(button);
            assertEquals("尚未配置", screen.keyHint);
            type("model", button);
            type("baseUrl", "https://example.com/v1");
            type("replacementKey", "token-" + button);
        }
        press("save");
        assertEquals("bailian", mapper.load().getDefaultProvider());
        for (AgentProvider id : AgentProvider.ordered()) {
            if (id == AgentProvider.CODEX) continue;
            var slot = mapper.load().getProviders().get(id);
            assertEquals("token-" + slot.getModel(), slot.getApi_key());
        }
        screen.applied(new AgentSettingsSession(mapper).view());
        assertFalse(screen.isSaving());
        assertEquals("", input("replacementKey"));
    }

    @Test
    public void embeddedEditorRebasesAfterEachApplyAndDiscardsOnlyModelDraftsOnCancel() throws Exception {
        var mapper = new AgentCatalogMapper(temp.getRoot().toPath());
        mapper.initializeIfMissing();
        screen = AgentSettingsScreen.embedded(new AgentSettingsSession(mapper).view(), requests::add);
        type("model", "one");
        type("baseUrl", "https://example.com/v1");
        type("replacementKey", "temporary-secret");
        press("save");
        assertTrue(screen.isSaving());
        press("cancel");
        assertEquals("temporary-secret", input("replacementKey"));
        new AgentSettingsSession(mapper).save(requests.get(0));
        screen.applied(new AgentSettingsSession(mapper).view());
        assertFalse(screen.isSaving());
        assertEquals("", input("replacementKey"));
        assertEquals("DeepSeek    已配置密钥", screen.summary());
        type("model", "two");
        press("save");
        assertEquals("", requests.get(1).getProviders().get("ds").getReplacementKey());
        screen.saveFailed("重试");
        assertEquals("two", input("model"));
        press("save");
        new AgentSettingsSession(mapper).save(requests.get(2));
        screen.applied(new AgentSettingsSession(mapper).view());
        type("replacementKey", "discard");
        press("selectQwen");
        press("cancel");
        assertEquals("two", input("model"));
        assertEquals("", input("replacementKey"));
        type("replacementKey", "discard");
        screen.fireOnClose();
        assertEquals("", input("replacementKey"));
        assertEquals("", screen.summary());
        assertFalse(screen.isSaving());
    }

    @Test
    public void resourceMatchesAllButtonFieldAndTemplateBindings() throws Exception {
        Class<?> type = AgentSettingsScreen.class;
        Ui ui = type.getAnnotation(Ui.class);
        assertFalse(ui.pause());
        String path = "/assets/mcbot/gui/" + UiResourceNames.xmlFileName(type, ui);
        Element window;
        try (var in = type.getResourceAsStream(path)) {
            assertNotNull(in);
            window = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in).getDocumentElement();
        }
        assertEquals("414 248", window.getAttribute("size"));
        assertEquals("FIT_GUI", window.getAttribute("type"));
        assertEquals("false", window.getAttribute("pause"));
        var controls = new HashMap<String, Element>();
        var children = window.getElementsByTagName("*");
        var fields = UiTemplateContext.templateFieldsFromHost(screen).keySet();
        var placeholder = Pattern.compile("\\{(\\w+)\\}");
        for (int i = 0; i < children.getLength(); i++) {
            var pane = (Element) children.item(i);
            if (pane.hasAttribute("id")) {
                assertTrue(controls.put(pane.getAttribute("id"), pane) == null);
            }
            var matcher = placeholder.matcher(pane.getAttribute("text") + pane.getAttribute("label"));
            while (matcher.find()) assertTrue(matcher.group(1), fields.contains(matcher.group(1)));
        }
        assertEquals(AgentSettingsLimits.MODEL, length(controls.get("model")));
        assertEquals(AgentSettingsLimits.BASE_URL, length(controls.get("baseUrl")));
        assertEquals(AgentSettingsLimits.API_KEY, length(controls.get("replacementKey")));
        for (var field : type.getDeclaredFields()) {
            Bind binding = field.getAnnotation(Bind.class);
            if (binding == null) continue;
            assertTrue(Modifier.isPrivate(field.getModifiers()));
            assertEquals(binding.password() ? "password" : "input", controls.remove(field.getName()).getTagName());
        }
        for (var method : type.getDeclaredMethods()) {
            if (!method.isAnnotationPresent(Bind.class)) continue;
            assertEquals("button", controls.remove(method.getName()).getTagName());
            assertEquals(0, method.getParameterCount());
            assertEquals(void.class, method.getReturnType());
        }
        assertTrue(controls.isEmpty());
    }

    private static int length(Element input) { return Integer.parseInt(input.getAttribute("maxlength")); }

    private void type(String name, String text) throws Exception {
        var field = AgentSettingsScreen.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(screen, text);
    }

    private String input(String name) throws Exception {
        var field = AgentSettingsScreen.class.getDeclaredField(name);
        field.setAccessible(true);
        return (String) field.get(screen);
    }

    private void press(String name) throws Exception {
        var action = AgentSettingsScreen.class.getDeclaredMethod(name);
        action.setAccessible(true);
        action.invoke(screen);
    }

    private static final class Client implements UiClientPort {
        @Override
        public <H extends UiHost> H show(Class<H> hostClass, Consumer<H> setup) {
            H host = hostClass.cast(new AgentSettingsScreen());
            setup.accept(host);
            host.fireOnOpen();
            return host;
        }

        @Override public void close(UiHost host) { host.fireOnClose(); }
        @Override public void refreshTemplates(UiHost host) {}
        @Override public void syncInputsFromFields(UiHost host) {}
        @Override public void setPaneState(UiHost host, String id, boolean visible, boolean enabled) {}
        @Override public void registerComponent(Class<? extends UiHost> type) {}
        @Override public void ensureInitialized() {}
    }
}
