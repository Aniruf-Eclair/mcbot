package mcbot.forge.aniruf.inventory.menu;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;
import static mcbot.agent.context.constant.ChatConfigKeys.*;
import static mcbot.control.editor.constant.ControlProtocol.*;
import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.AgentSettingsWire;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.mapper.ChatConfigMapper;
import mcbot.control.editor.ControlEdits;
import mcbot.control.panel.domain.PublicLogView;
import mcbot.agent.catalog.domain.AgentCatalogRaw;
import mcbot.agent.catalog.domain.AgentSettingsParam;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.common.json.table.mapper.JsonTableMappers;
import mcbot.forge.console.ForgePublicLogConfig;
import mcbot.log.broadcast.PublicLogSettings;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ForgeControlServerTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private final Thread server = Thread.currentThread();
    private final BlockingQueue<Runnable> callbacks = new LinkedBlockingQueue<>();
    private final UUID viewer = UUID.randomUUID();
    private final UUID request = UUID.randomUUID();
    private final Menu menu = new Menu();
    private final byte[] change = AgentSettingsWire.changes(new AgentSettingsParam("ds", Map.of(), true, false));
    private ControlEdits edits;
    private AgentCatalogMapper mapper;
    private ForgePublicLogConfig logs;
    private Path logFile;
    private volatile long now;

    @Before
    public void setUp() {
        var path = temp.getRoot().toPath();
        mapper = new AgentCatalogMapper(path);
        mapper.save(AgentCatalogDocuments.of("ds", Map.of(
                AgentProvider.DS, AgentCatalogDocuments.slot("local-test-key", "http://127.0.0.1", "test", false, false)
        ), false, false, 0L));
        logFile = path.resolve("serverconfig/mcbot-server.toml");
        logs = ForgePublicLogConfig.open(logFile);
        edits = ForgeControlServer.create(path, callbacks::add, () -> now, () -> CompletableFuture.completedFuture(false),
                () -> fail("An unchanged model must not clear the HUD"), logs);
    }

    @After public void tearDown() {
        edits.close();
        PublicLogSettings.reset();
    }

    @Test
    public void staleLogPageCannotOverwriteAnotherEditorsApplyAndReopeningReadsIt() throws Exception {
        open();
        var initial = ForgePublicLogWire.readView(menu.view);
        assertEquals(new PublicLogView(false, false, false, false), initial);
        var other = new Menu();
        var player = UUID.randomUUID();
        var id = UUID.randomUUID();
        edits.open(player, id, other);
        next().run();
        var changed = initial.withEnabled(true).withErrorsOnly(true);
        edits.save(player, id, 1, ForgePublicLogWire.page(changed));
        next().run();
        assertEquals(SAVED, other.code);
        assertArrayEquals(ForgePublicLogWire.page(changed), other.fresh);
        assertFalse(new String(other.fresh, UTF_8).contains("models"));
        assertFalse(new String(other.fresh, UTF_8).contains("context"));
        assertFalse(new String(menu.view, UTF_8).contains(logFile.toString()));

        edits.save(viewer, request, 1, ForgePublicLogWire.page(initial.withAgentErrors(true)));
        next().run();
        assertTrue(AgentSettingsWire.message(menu.code).contains("已更改"));
        assertArrayEquals(new byte[0], menu.fresh);
        edits.exit(viewer, request, false);
        edits.open(viewer, UUID.randomUUID(), menu);
        next().run();
        assertEquals(changed, ForgePublicLogWire.readView(menu.view));
    }

    @Test
    public void logSavesRespectMenuRevocationRequestAttemptAndExpiry() throws Exception {
        open();
        var data = ForgePublicLogWire.page(new PublicLogView(false, false, false, true));
        edits.save(viewer, UUID.randomUUID(), 1, data);
        edits.save(viewer, request, 2, data);
        synchronized (logs) {
            edits.save(viewer, request, 1, data);
            menu.allowed = false;
            edits.tick();
        }
        menu.allowed = true;
        open(); // Wait for the retired write on the same serial queue.
        now += EDIT_TIMEOUT;
        edits.save(viewer, request, 1, data);
        assertEquals(2, menu.expired);
        assertEquals(0, menu.responses);
        assertFalse(Files.exists(logFile));
        assertFalse(logs.snapshot().isAgentErrors());
    }

    @Test
    public void malformedOrMixedLogPagesNeverReachEitherStore() throws Exception {
        open();
        var valid = new String(ForgePublicLogWire.page(new PublicLogView(true, false, true, false)), UTF_8);
        int attempt = 0;
        for (String invalid : List.of(
                "{\"publicLogs\":null}",
                valid.replace("\"enabled\":true", "\"enabled\":\"true\""),
                valid.replace("\"enabled\":true", "\"enabled\":false,\"enabled\":true"),
                valid.replace(",\"agentErrors\":false", ""),
                valid.replace("\"enabled\":", "\"path\":\"secret\",\"enabled\":"),
                "{\"baseline\":{}," + valid.substring(1),
                "{\"context\":{}," + valid.substring(1),
                valid.substring(0, valid.length() - 1) + "," + new String(change, UTF_8).substring(1))) {
            edits.save(viewer, request, ++attempt, invalid.getBytes(UTF_8));
            next().run();
            assertEquals(FAILED, menu.code);
            assertArrayEquals(new byte[0], menu.fresh);
        }
        assertFalse(Files.exists(logFile));
        assertFalse(mapper.load().isMinecraftThinkingOff());
        assertEquals(ChatConfig.DEFAULTS, new ChatConfigMapper(temp.getRoot().toPath()).load());
    }

    @Test
    public void rechecksAuthorityBeforeReadDeliveryAndSave() throws Exception {
        menu.allowed = false;
        edits.open(viewer, request, menu);
        assertTrue(callbacks.isEmpty());
        menu.allowed = true;
        edits.open(viewer, request, menu);
        var read = next();
        menu.allowed = false;
        read.run();
        assertNull(menu.view);
        assertEquals(1, menu.expired);

        menu.allowed = true;
        open();
        edits.save(UUID.randomUUID(), request, 1, change);
        edits.save(viewer, UUID.randomUUID(), 1, change);
        menu.allowed = false;
        edits.save(viewer, request, 1, change);
        menu.allowed = true;
        edits.exit(viewer, request, true);
        assertFalse(mapper.load().isMinecraftThinkingOff());
        assertEquals(2, menu.expired);
        assertEquals(0, menu.returns);
        assertTrue(callbacks.isEmpty());
    }

    @Test
    public void cancelAndReentryDropLateReadsAndFailedSaves() throws Exception {
        edits.open(viewer, request, menu);
        var stale = next();
        edits.exit(viewer, request, false);
        stale.run();
        assertNull(menu.view);
        open();
        edits.save(viewer, request, 1, new byte[MAX_BYTES + 1]);
        var error = next();
        edits.exit(viewer, request, true);
        assertEquals(0, menu.returns);
        var next = UUID.randomUUID();
        edits.open(viewer, next, menu);
        next().run();
        error.run();
        edits.exit(viewer, request, true);
        assertEquals(0, menu.responses);
        assertEquals(0, menu.returns);
        edits.exit(viewer, next, true);
        edits.exit(viewer, next, true);
        assertEquals(1, menu.returns);
        assertFalse(mapper.load().isMinecraftThinkingOff());
    }

    @Test
    public void revokedBeforeCommitCannotOverwriteCatalog() throws Exception {
        open();
        var lock = JsonTableMappers.mapper(AgentCatalogRaw.class, temp.getRoot().toPath());
        synchronized (lock) {
            edits.save(viewer, request, 1, change);
            menu.allowed = false;
            edits.tick();
        }
        // The next load is behind the retired save on the same serial disk queue.
        var other = new Menu();
        edits.open(UUID.randomUUID(), UUID.randomUUID(), other);
        while (other.view == null) next().run();
        assertFalse(mapper.load().isMinecraftThinkingOff());
        assertEquals(1, menu.expired);
        assertEquals(0, menu.responses);
    }

    @Test
    public void disconnectBeforeCommitRetiresTheWriteWithoutWaitingForATick() throws Exception {
        open();
        var lock = JsonTableMappers.mapper(AgentCatalogRaw.class, temp.getRoot().toPath());
        synchronized (lock) {
            edits.save(viewer, request, 1, change);
            edits.disconnect(viewer);
        }
        var rejoined = new Menu();
        edits.open(viewer, UUID.randomUUID(), rejoined);
        while (rejoined.view == null) next().run();
        assertFalse(AgentSettingsWire.readView(rejoined.view).getModels().isThinkingOff());
        assertFalse(mapper.load().isMinecraftThinkingOff());
        assertEquals(0, menu.responses);
        assertEquals(0, menu.returns);
    }

    @Test
    public void ignoresReplaysAndSuccessfulAcknowledgementAfterMenuLoss() throws Exception {
        open();
        edits.save(viewer, request, 1, new byte[0]);
        next().run();
        assertEquals(FAILED, menu.code);
        edits.save(viewer, request, 1, change);
        edits.save(viewer, request, 2, change);
        edits.save(viewer, request, 3, change);
        var receipt = next();
        assertTrue(mapper.load().isMinecraftThinkingOff());
        menu.allowed = false;
        receipt.run();
        assertEquals(1, menu.responses);
        assertEquals(1, menu.expired);
        assertEquals(0, menu.returns);
        assertTrue(callbacks.isEmpty());
    }

    @Test
    public void deadlinesAndShutdownRetireInFlightCallbacks() throws Exception {
        edits.open(viewer, request, menu);
        var read = next();
        now += REQUEST_TIMEOUT;
        edits.tick();
        read.run();
        assertNull(menu.view);
        open();
        now += EDIT_TIMEOUT;
        edits.exit(viewer, request, true);
        assertEquals(2, menu.expired);
        assertEquals(0, menu.returns);
        open();
        edits.save(viewer, request, 1, change);
        var receipt = next();
        edits.close();
        receipt.run();
        edits.exit(viewer, request, true);
        assertEquals(0, menu.responses);
        assertEquals(0, menu.returns);
    }

    @Test
    public void onlyNextAttemptCanApplyAndRepliesContainOnlyTheCommittedPage() throws Exception {
        open();
        assertFalse(new String(menu.view, UTF_8).contains("local-test-key"));
        var initial = AgentSettingsWire.readView(menu.view);
        assertTrue(initial.getModels().getProviders().get("ds").isHasKey());
        assertEquals(ChatConfig.DEFAULTS, AgentSettingsWire.context(initial));
        edits.save(viewer, request, 2, change);
        edits.save(viewer, request, 1, change);
        next().run();
        assertEquals(SAVED, menu.code);
        assertFalse(new String(menu.fresh, UTF_8).contains("local-test-key"));
        var model = AgentSettingsWire.readView(menu.fresh);
        assertNull(model.getContext());
        assertTrue(model.getModels().isThinkingOff());

        var config = ChatConfig.REGISTRY.snapshot(Map.of(TRIGGER_PERCENT, 52));
        edits.save(viewer, request, 1, change);
        edits.save(viewer, request, 2, AgentSettingsWire.changes(config));
        next().run();
        assertEquals(SAVED, menu.code);
        var context = AgentSettingsWire.readView(menu.fresh);
        assertNull(context.getModels());
        assertEquals(config, AgentSettingsWire.context(context));
        assertEquals(2, menu.responses);
        assertTrue(callbacks.isEmpty());
    }

    @Test
    public void editsOnOnePageNeverAcknowledgeAnExternalWriteOnTheOther() throws Exception {
        open();
        var chat = new ChatConfigMapper(temp.getRoot().toPath());
        var other = chat.save(ChatConfig.DEFAULTS, Map.of(TRIGGER_PERCENT, 53), () -> true);
        edits.save(viewer, request, 1, change);
        next().run();
        assertEquals(SAVED, menu.code);
        edits.save(viewer, request, 2, AgentSettingsWire.changes(ChatConfig.DEFAULTS));
        next().run();
        assertTrue(AgentSettingsWire.message(menu.code).contains("已更改"));
        assertArrayEquals(new byte[0], menu.fresh);
        assertEquals(other, chat.load());

        // The model baseline is the committed version, even when a later apply is rejected.
        var modified = mapper.load();
        modified.setMinecraftDevPrompt(true);
        mapper.save(modified);
        edits.save(viewer, request, 3, change);
        next().run();
        assertTrue(AgentSettingsWire.message(menu.code).contains("已更改"));
        assertTrue(mapper.load().isMinecraftDevPrompt());
    }

    @Test
    public void invalidKeysRangesCrossFieldsAndMixedPagesNeverReachDisk() throws Exception {
        open();
        var chat = new ChatConfigMapper(temp.getRoot().toPath());
        int attempt = 0;
        for (String invalid : List.of(
                "{\"context\":{\"unknown\":5}}",
                "{\"context\":{\"" + TRIGGER_PERCENT + "\":99}}",
                "{\"context\":{\"" + TRIGGER_PERCENT + "\":3}}",
                "{\"context\":{\"" + TRIGGER_PERCENT + "\":48.5}}",
                "{\"context\":{\"" + TRIGGER_PERCENT + "\":48},\"definitions\":[]}",
                "{\"context\":{\"" + TRIGGER_PERCENT + "\":48}," + new String(change, UTF_8).substring(1),
                "test-private-key")) {
            edits.save(viewer, request, ++attempt, invalid.getBytes(UTF_8));
            next().run();
            assertNotEquals(SAVED, menu.code);
            assertArrayEquals(new byte[0], menu.fresh);
            assertFalse(AgentSettingsWire.message(menu.code).contains("private"));
            assertEquals(ChatConfig.DEFAULTS, chat.load());
            assertFalse(mapper.load().isMinecraftThinkingOff());
        }
    }

    @Test
    public void replacingWorldIgnoresOldSavesExitsAndReadCallbacks() throws Exception {
        edits.open(viewer, request, menu);
        var old = next();
        edits.close();
        var directory = temp.newFolder().toPath();
        edits = ForgeControlServer.create(directory, callbacks::add, () -> now, () -> CompletableFuture.completedFuture(false),
                () -> {}, ForgePublicLogConfig.open(directory.resolve("serverconfig/mcbot-server.toml")));
        var second = UUID.randomUUID();
        edits.open(viewer, second, menu);
        old.run();
        assertNull(menu.view);
        next().run();
        assertFalse(AgentSettingsWire.readView(menu.view).getModels().getProviders().get("ds").isHasKey());
        edits.save(viewer, request, 1, change);
        edits.exit(viewer, request, true);
        assertTrue(callbacks.isEmpty());
        assertEquals(0, menu.returns);
        edits.exit(viewer, second, true);
        assertEquals(1, menu.returns);
    }

    private void open() throws Exception {
        edits.open(viewer, request, menu);
        next().run();
        assertNotNull(menu.view);
    }

    private Runnable next() throws InterruptedException {
        var work = callbacks.poll(5, SECONDS);
        assertNotNull(work);
        return work;
    }

    private final class Menu implements ControlEdits.Menu {
        boolean allowed = true;
        byte[] view;
        int responses;
        byte[] fresh;
        int code;
        int returns;
        int expired;

        @Override public boolean allowed() { assertSame(server, Thread.currentThread()); return allowed; }
        @Override public void show(byte[] view) { this.view = view; }
        @Override public void saved(int attempt, int result, byte[] page) {
            assertSame(server, Thread.currentThread());
            responses++;
            code = result;
            fresh = page;
        }
        @Override public void expired() { expired++; }
        @Override public void reopen() { returns++; }
    }
}
