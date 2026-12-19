package mcbot.forge.ui;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;
import static mcbot.agent.context.constant.ChatConfigKeys.TRIGGER_PERCENT;
import static mcbot.control.editor.constant.ControlProtocol.*;
import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Consumer;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.agent.context.mapper.ChatConfigMapper;
import mcbot.agent.ui.AgentSettingsScreen;
import mcbot.agent.workspace.constant.WorkspaceLayout;
import mcbot.control.editor.ControlEdits;
import mcbot.control.editor.SettingsNavigation;
import mcbot.control.panel.ui.ControlPanelScreen;
import mcbot.control.panel.ui.PublicLogPage;
import mcbot.forge.aniruf.inventory.menu.ForgeControlServer;
import mcbot.forge.console.ForgePublicLogConfig;
import mcbot.forge.server.ForgeServerEvents;
import mcbot.log.broadcast.PublicLogSettings;
import mcbot.log.broadcast.domain.PublicLogOptions;
import mcbot.agent.integration.chat.AgentChat;
import mcbot.agent.integration.lifecycle.AgentServerBootstrap;
import mcbot.agent.integration.workspace.AgentWorkspace;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.server.event.PlayerJoined;
import mcbot.platform.ui.UiClientPort;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.UiPlatforms;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Real server queue, mappers, page codecs, forms and navigation. No game or HTTP. */
public class ForgeControlPanelTest implements ControlEdits.Menu {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private final BlockingQueue<Runnable> callbacks = new LinkedBlockingQueue<>();
    private final UUID viewer = UUID.randomUUID();
    private final UUID request = UUID.randomUUID();
    private final AgentServerBootstrap agent = new AgentServerBootstrap();
    private final ForgeServerEvents events = new ForgeServerEvents();
    private final SettingsNavigation navigation = new SettingsNavigation(this::exit, 0);
    private AgentCatalogMapper catalog;
    private ChatConfigMapper chat;
    private ControlEdits edits;
    private ForgeControlPanel editor;
    private ControlPanelScreen panel;
    private AgentSettingsScreen models;
    private Path logFile;
    private int attempt;
    private int returns;
    private int windows;
    private long now;
    private int modelChanges;

    @Before public void setUp() throws Exception {
        var directory = temp.getRoot().toPath();
        catalog = new AgentCatalogMapper(directory);
        catalog.save(AgentCatalogDocuments.of("ds", Map.of(
                AgentProvider.DS, AgentCatalogDocuments.slot("ds-local-only", "https://example.org", "ds-test", false, false),
                AgentProvider.BAILIAN, AgentCatalogDocuments.slot("", "https://example.org", "qw-test", false, false)
        ), false, true, 0L));
        chat = new ChatConfigMapper(directory);
        UiPlatforms.install(new HeadlessClient());
        logFile = temp.newFolder("save").toPath().resolve("serverconfig/mcbot-server.toml");
        edits = ForgeControlServer.create(directory, callbacks::add, () -> now,
                () -> agent.resetContext(events), () -> {
                    modelChanges++;
                    agent.modelChanged(events);
                }, ForgePublicLogConfig.open(logFile));
        edits.open(viewer, request, this);
        receive();
        assertTrue(Files.isRegularFile(directory.resolve("agent_context.json")));
        panel = (ControlPanelScreen) editor.host();
        models = (AgentSettingsScreen) panel.slot("models");
    }

    @After public void tearDown() {
        if (editor != null) editor.close();
        if (edits != null) edits.close();
        events.publishServerStoppingOnce();
        PublicLogSettings.reset();
        UiPlatforms.clear();
    }

    @Test public void appliesWorldLogSwitchesIndependentlyAndKeepsAgentDrafts() throws Exception {
        press(panel, "editModels");
        type(models, "model", "unsaved-model");
        press(panel, "contextTab");
        type(panel.slot("row0"), "value", "52");
        press(panel, "publicLogs");
        var page = (PublicLogPage) panel.slot("logsPage");
        assertEquals("关", page.agentErrorsLabel);
        press(page, "toggleEnabled");
        press(page, "cancelLogs");
        press(page, "applyLogs");
        assertEquals(0, attempt);
        assertFalse(Files.exists(logFile));

        press(page, "toggleAgentErrors");
        applyLogs(page, new PublicLogOptions(false, false, false, true));
        press(page, "toggleEnabled");
        press(page, "toggleToolCalls");
        applyLogs(page, new PublicLogOptions(true, false, true, true));
        assertTrue(PublicLogSettings.shouldEmitToolCallLine(false));
        press(page, "toggleErrorsOnly");
        press(page, "toggleAgentErrors");
        applyLogs(page, new PublicLogOptions(true, true, true, false));
        assertFalse(PublicLogSettings.shouldEmitToolCallLine(false));
        assertTrue(PublicLogSettings.shouldEmitToolCallLine(true));
        press(page, "toggleToolCalls");
        applyLogs(page, new PublicLogOptions(true, true, false, false));
        assertFalse(PublicLogSettings.shouldEmitToolCallLine(true));

        press(panel, "contextTab");
        assertEquals("52", value(panel.slot("row0"), "value"));
        press(panel, "modelTab");
        assertEquals("unsaved-model", value(models, "model"));
        assertEquals("ds-test", catalog.load().getProviders().get(AgentProvider.DS).getModel());
        assertNotEquals(52, chat.load().value(TRIGGER_PERCENT));
        assertEquals(4, attempt);
        var expected = PublicLogSettings.snapshot();
        assertEquals(expected, ForgePublicLogConfig.open(logFile).snapshot());
    }

    private void applyLogs(PublicLogPage page, PublicLogOptions expected) throws Exception {
        press(page, "applyLogs");
        assertTrue(panel.isSavingLogs());
        receive();
        assertFalse(panel.isSavingLogs());
        assertTrue(page.status.contains("已生效"));
        assertEquals(expected, PublicLogSettings.snapshot());
    }

    @Test public void changingWorldRejectsTheOldPanelAndKeepsItsDraft() throws Exception {
        var other = temp.newFolder("next").toPath().resolve("serverconfig/mcbot-server.toml");
        ForgePublicLogConfig.open(other);
        press(panel, "publicLogs");
        var page = (PublicLogPage) panel.slot("logsPage");
        press(page, "toggleAgentErrors");
        press(page, "applyLogs");
        receive();
        assertFalse(panel.isSavingLogs());
        assertTrue(page.status.contains("已更改"));
        assertEquals("开", page.agentErrorsLabel);
        assertFalse(PublicLogSettings.snapshot().isAgentErrors());
        assertFalse(Files.exists(logFile));
        assertFalse(Files.exists(other));
    }

    @Test public void confirmedResetArchivesOnlyTheWorldContextAndKeepsUnsavedDrafts() throws Exception {
        var directory = temp.getRoot().toPath();
        var workspace = temp.newFolder("world").toPath();
        var context = Files.createDirectory(workspace.resolve("context"));
        var log = Files.writeString(context.resolve("transcript.jsonl"), "old conversation");
        var config = Files.readString(directory.resolve("agent_context.json"));
        var providers = Files.readString(directory.resolve("agent_catalog.json"));
        join(events, workspace);

        press(panel, "editModels");
        type(models, "model", "unsaved-model");
        press(panel, "contextTab");
        type(panel.slot("row0"), "value", "52");
        press(panel, "resetContext");
        press(panel, "cancelReset");
        assertEquals(0, attempt);
        assertTrue(Files.exists(log));
        press(panel, "resetContext");
        press(panel, "confirmReset");
        assertTrue(panel.isResetting());
        receive();
        assertFalse(panel.isResetting());
        assertTrue(panel.status.contains("已开启新对话"));
        assertFalse(Files.exists(context));
        try (var archived = Files.list(workspace.resolve("context-history"))) {
            var archivedLog = archived.findFirst().orElseThrow().resolve(log.getFileName());
            assertEquals("old conversation", Files.readString(archivedLog));
        }
        assertEquals(config, Files.readString(directory.resolve("agent_context.json")));
        assertEquals(providers, Files.readString(directory.resolve("agent_catalog.json")));
        assertEquals("52", value(panel.slot("row0"), "value"));
        press(panel, "modelTab");
        assertEquals("unsaved-model", value(models, "model"));
        assertEquals(1, attempt);
    }

    @Test public void panelFromAnotherWorldCannotResetTheActiveChat() throws Exception {
        var other = new ForgeServerEvents();
        var workspace = temp.newFolder("other").toPath();
        var context = Files.createDirectory(workspace.resolve("context"));
        try {
            join(other, workspace);
            press(panel, "editContext");
            type(panel.slot("row0"), "value", "52");
            press(panel, "resetContext");
            press(panel, "confirmReset");
            receive();
            assertFalse(panel.isResetting());
            assertTrue(panel.status.contains("初始化失败"));
            assertTrue(Files.isDirectory(context));
            assertEquals("52", value(panel.slot("row0"), "value"));
            press(panel, "apply");
            receive();
            assertEquals(52, chat.load().value(TRIGGER_PERCENT));
        } finally {
            other.publishServerStoppingOnce();
        }
    }

    private void join(ForgeServerEvents world, Path workspace) throws InterruptedException {
        agent.install(world, () -> AgentWorkspace.openWorld(temp.getRoot().toPath(), workspace, null), AgentChat::silent);
        world.publish(new PlayerJoined(new PlayerRef(new EntityRef(viewer, "minecraft:overworld"))));
        // Let the asynchronous first login open its workspace before resetting or stopping the test server.
        var sandbox = workspace.resolve(WorkspaceLayout.SANDBOX);
        long deadline = System.nanoTime() + SECONDS.toNanos(5);
        while (!Files.isDirectory(sandbox) && System.nanoTime() < deadline) Thread.sleep(10);
        assertTrue("Agent workspace did not open", Files.isDirectory(sandbox));
    }

    @Test public void mixesSavesAndRetriesWithoutLosingOtherDraftOrReturningEarly() throws Exception {
        assertTrue(panel.configSummary.contains("5 个参数"));
        press(panel, "editModels");
        press(models, "selectQwen");
        press(models, "save");
        receive();
        assertTrue(models.status.contains("密钥"));
        type(models, "replacementKey", "qw-local-only");
        press(panel, "contextTab");
        var trigger = panel.slot("row0");
        type(trigger, "value", "5");
        press(panel, "apply");
        receive();
        assertTrue(panel.status.contains("小于"));
        type(trigger, "value", "52");
        press(panel, "modelTab");
        assertEquals("qw-local-only", value(models, "replacementKey"));
        press(models, "save");
        receive();
        assertEquals(1, modelChanges);
        receive();
        assertEquals("bailian", catalog.load().getDefaultProvider());
        assertEquals("", value(models, "replacementKey"));
        assertTrue(models.status.contains("下一次查询"));
        type(models, "model", "qw-next");
        press(panel, "contextTab");
        assertEquals("52", value(trigger, "value"));
        press(panel, "apply");
        receive();
        assertEquals(52, chat.load().value(TRIGGER_PERCENT));
        assertTrue(panel.status.contains("下一次查询"));
        type(trigger, "value", "53");
        press(panel, "apply");
        receive();
        assertEquals(53, chat.load().value(TRIGGER_PERCENT));
        press(panel, "modelTab");
        assertEquals("qw-next", value(models, "model"));
        press(models, "save");
        receive();
        assertEquals(2, modelChanges);
        receive();
        var saved = catalog.load().getProviders().get(AgentProvider.BAILIAN);
        assertEquals("qw-next", saved.getModel());
        assertEquals("qw-local-only", saved.getApi_key());
        assertEquals(6, attempt);
        assertEquals(1, windows);
        assertEquals(0, returns);
        press(panel, "back");
        assertEquals(1, returns);
        editor.close();
        navigation.finish();
        assertEquals(1, returns);
    }

    @Test public void timeoutAndForcedDiscardClearHiddenSecretsAndNeverReopen() throws Exception {
        press(panel, "editModels");
        type(models, "replacementKey", "discard-me");
        press(panel, "contextTab");
        now += EDIT_TIMEOUT;
        edits.tick();
        assertEquals("", value(models, "replacementKey"));
        assertTrue(navigation.leaving());
        navigation.finish();
        assertEquals(0, returns);
        assertEquals(0, attempt);
    }

    @Override public boolean allowed() { return true; }
    @Override public void show(byte[] view) {
        assertRedacted(view);
        editor = new ForgeControlPanel(view, changes -> {
            navigation.saving(now);
            edits.save(viewer, request, ++attempt, changes);
        }, navigation::removed);
        navigation.editing(now);
    }
    @Override public void saved(int sequence, int code, byte[] fresh) {
        assertEquals(attempt, sequence);
        assertTrue(navigation.saving());
        assertRedacted(fresh);
        navigation.editing(now);
        editor.saved(code, fresh);
    }
    @Override public void reopen() { returns++; }
    @Override public void expired() { editor.close(); }

    private void exit(boolean reopen) { edits.exit(viewer, request, reopen); }

    private static void assertRedacted(byte[] data) {
        assertTrue(data.length <= MAX_BYTES);
        assertFalse(new String(data, UTF_8).contains("local-only"));
    }

    private void receive() throws InterruptedException {
        Runnable work = callbacks.poll(5, SECONDS);
        assertNotNull(work);
        work.run();
    }

    private static void press(UiHost host, String action) throws Exception {
        var method = host.getClass().getDeclaredMethod(action);
        method.setAccessible(true);
        method.invoke(host);
    }

    private static void type(UiHost host, String name, String text) throws Exception {
        var field = host.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(host, text);
        host.fireInputChanged(name);
    }

    private static String value(UiHost host, String name) throws Exception {
        var field = host.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return (String) field.get(host);
    }

    private final class HeadlessClient implements UiClientPort {
        @Override public <H extends UiHost> H show(Class<H> type, Consumer<H> setup) {
            windows++;
            var host = type.cast(new ControlPanelScreen());
            setup.accept(host);
            host.fireOnOpen();
            return host;
        }
        @Override public void close(UiHost host) { assertTrue(navigation.requestReturn(now)); }
        @Override public void refreshTemplates(UiHost host) {}
        @Override public void syncInputsFromFields(UiHost host) {}
        @Override public void setPaneState(UiHost host, String id, boolean visible, boolean enabled) {}
        @Override public void registerComponent(Class<? extends UiHost> type) {}
        @Override public void ensureInitialized() {}
    }
}
