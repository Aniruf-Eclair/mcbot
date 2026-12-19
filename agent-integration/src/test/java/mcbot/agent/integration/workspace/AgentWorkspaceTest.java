package mcbot.agent.integration.workspace;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import mcbot.agent.integration.chat.AgentChat;
import mcbot.agent.integration.lifecycle.AgentServerBootstrap;
import mcbot.agent.integration.mcp.AgentToolSource;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.aniruf.experience.catalog.ExperienceCatalog;
import mcbot.aniruf.experience.catalog.domain.TopicParam;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.lua.exception.LuaException;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.exception.McpException;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.server.ServerEventListener;
import mcbot.platform.api.server.ServerEvents;
import mcbot.platform.api.server.event.PlayerJoined;
import mcbot.platform.api.server.event.PlayerLeft;
import mcbot.platform.api.server.event.ServerStopping;
import mcbot.platform.console.ConsoleMcpWiring;
import mcbot.platform.storage.Storage;
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.file.mcp.WorkspaceFileMcpController;
import mcbot.workspace.shell.mcp.WorkspaceShellMcpController;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class AgentWorkspaceTest {
    private static final ToolPolicyParam TRUSTED = new ToolPolicyParam(false, true, false);
    private static final String SCRIPT = "/lua/scripts/shared.lua";
    private static final Map<String, Object> WRITE = Map.of("path", SCRIPT, "content", "return 42");
    private static final String HOOK = "/hook/scripts/test.lua";
    private static final String EXPERIENCE = "/experience/scripts/test.lua";
    private static final String NOTE = "/experience/notes/edge_movement.md";
    private final PlayerRef viewer = new PlayerRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
    private final AgentServerBootstrap server = new AgentServerBootstrap();
    private final List<Class<?>> worldLookups = new ArrayList<>();
    private final AgentToolSource tools = new AgentToolSource(new McpToolDispatcher.Session() {
        @Override public Executor worker() { return Runnable::run; }
        @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
            throw new AssertionError("File operations must stay off the server thread");
        }
    }, type -> {
        worldLookups.add(type);
        return null;
    }, null);
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private StorageRoots first;

    @Before public void install() {
        Path game = temp.getRoot().toPath();
        first = new StorageRoots(() -> game, () -> game.resolve("first"));
        Storage.install(first);
    }

    @After public void stop() {
        server.close();
        Storage.clear();
    }

    @Test public void modelEditsPersistAcrossWorldsAndDeletingOverridesRestoresInstanceFiles() {
        var paths = List.of(HOOK, EXPERIENCE, NOTE);
        try (var world = AgentWorkspace.openCurrent(tools)) {
            var model = world.queryTools(TRUSTED).getExecutor();
            var catalog = ExperienceCatalog.load(getClass().getClassLoader());
            assertEquals(catalog.read(new TopicParam("edge_movement")).getText(), read(model, NOTE));
            assertSource(model, NOTE, "INSTANCE");
            for (var path : paths) {
                model.execute("file_write", Map.of("path", "/instance" + path, "content", "base"));
                assertEquals("base", read(model, path));
                model.execute("workspace_shell", Map.of("command", "echo -n local > " + path));
                assertEquals("local", read(model, "/world" + path));
                assertSource(model, path, "WORLD");
            }
            Storage.install(new StorageRoots(first.instance(), () -> temp.getRoot().toPath().resolve("second")));
            assertThrows(McpException.class, () -> read(model, NOTE));
        }
        try (var world = AgentWorkspace.openCurrent(tools)) {
            var model = world.queryTools(TRUSTED).getExecutor();
            for (var path : paths) {
                assertEquals("base", read(model, path));
                assertSource(model, path, "INSTANCE");
            }
        }
        Storage.install(first);
        try (var world = AgentWorkspace.openCurrent(tools)) {
            var model = world.queryTools(TRUSTED).getExecutor();
            for (var path : paths) {
                assertEquals("local", read(model, path));
                model.execute("file_delete", Map.of("path", path));
                assertEquals("base", read(model, path));
                assertSource(model, path, "INSTANCE");
            }
        }
    }

    @Test(timeout = 15000)
    public void authorizedLuaReadsSavedScriptsWithoutRunningThemAndCannotAccessNotes() throws Exception {
        try (var world = AgentWorkspace.openCurrent(tools)) {
            var model = world.queryTools(TRUSTED).getExecutor();
            var lua = world.authorizedLua(TRUSTED);
            String source = "file_write('/tmp/ran', 'yes')";
            for (var path : List.of(HOOK, EXPERIENCE)) {
                model.execute("file_write", Map.of("path", path, "content", source));
                var outcomes = lua.submitAll(List.of(
                        "assert(file_read('" + path + "') == [[" + source + "]] and #file_list('/tmp') == 0)",
                        "file_write('" + path + "', 'bad')",
                        "file_write('/instance" + path + "', 'bad')"));
                assertEquals(LuaOutcome.SUCCESS, outcomes.get(0).get(5, SECONDS));
                assertEquals(LuaOutcome.FAILED, outcomes.get(1).get(5, SECONDS));
                assertEquals(LuaOutcome.FAILED, outcomes.get(2).get(5, SECONDS));
                assertEquals(source, read(model, path));
            }
            model.execute("file_write", Map.of("path", NOTE, "content", "world note"));
            for (var prefix : List.of("", "/world", "/instance")) {
                var outcomes = lua.submitAll(List.of("file_read('" + prefix + NOTE + "')",
                        "file_write('" + prefix + NOTE + "', 'bad')"));
                for (var outcome : outcomes) assertEquals(LuaOutcome.FAILED, outcome.get(5, SECONDS));
            }
            assertEquals("world note", read(model, NOTE));
        }
    }

    @Test public void worldOnlyHostRegistersBothModulesWithoutOpeningInstanceStorage() throws Exception {
        var root = first.world().agentWorkspaceDirectory();
        try (var world = AgentWorkspace.openWorld(first.instance().jsonTableDirectory(), root, null);
             var host = world.host()) {
            host.activate();
            var files = host.workspace().files();
            assertFalse(files.list("/").contains("/instance"));
            assertTrue(files.list("/experience/notes").isEmpty());
            for (var path : List.of(HOOK, EXPERIENCE, NOTE)) {
                files.write(new WriteParam(path, "save"));
                assertEquals("save", files.read("/world" + path));
                assertEquals("workspace.denied", assertThrows(WorkspaceException.class,
                        () -> files.write(new WriteParam("/instance" + path, "bad"))).getCode());
            }
        }
        assertFalse(Files.exists(first.instance().workspaceDirectory()));
    }

    @Test public void unsafeDefaultNoteFailsBeforeAnyToolsAreBound() throws Exception {
        var target = temp.newFile("untouched").toPath();
        var note = first.instance().workspaceDirectory().resolve(NOTE.substring(1));
        Files.createDirectories(note.getParent());
        Files.createSymbolicLink(note, target);
        var failure = assertThrows(WorkspaceException.class, () -> AgentWorkspace.openCurrent(tools));
        assertEquals("workspace.denied", failure.getCode());
        assertTrue(worldLookups.isEmpty());
        assertEquals(target, Files.readSymbolicLink(note));
        assertEquals("", Files.readString(target));
    }

    private static String read(QueryToolExecutor model, String path) {
        return JsonParser.parseString(model.execute("file_read", Map.of("path", path))).getAsString();
    }

    private static void assertSource(QueryToolExecutor model, String path, String source) {
        var directory = path.substring(0, path.lastIndexOf('/'));
        var entries = JsonParser.parseString(model.execute("file_list",
                Map.of("path", directory, "detailed", true))).getAsJsonArray();
        var entry = new JsonObject();
        entry.addProperty("path", path);
        entry.addProperty("source", source);
        assertTrue(entries.toString(), entries.contains(entry));
    }

    @Test(timeout = 15000)
    public void trustedModelAndLuaShareOnlyTheirAuthorizedMountsAcrossSilenceAndReset() throws Exception {
        var events = new Events();
        var world = AgentWorkspace.openCurrent(tools);
        assertTrue(worldLookups.contains(PerceptionMcpController.class));
        assertFalse(worldLookups.contains(WorkspaceFileMcpController.class));
        assertFalse(worldLookups.contains(WorkspaceShellMcpController.class));
        server.install(events, () -> world, AgentChat::silent);
        assertFalse(world.host().isActive());
        events.listener.onServerEvent(new PlayerJoined(viewer));
        assertTrue(server.resetContext(events).toCompletableFuture().get(5, SECONDS));
        var selected = world.queryTools(TRUSTED);
        var model = selected.getExecutor();
        assertEquals(8, selected.getSelection().getTools().stream()
                .filter(t -> t.getContributionGroup() == Group.WORKSPACE).count());
        assertEquals("true", model.execute("FILE-WRITE", WRITE));
        model.execute("file_write", Map.of("path", "/tmp/shared", "content", "same session"));
        var borrowed = world.host().workspace().files();
        assertEquals("same session", borrowed.read("/tmp/shared"));
        assertEquals("return 42", borrowed.read(SCRIPT));
        assertEquals("return 42", JsonParser.parseString(model.execute("workspace_shell",
                Map.of("command", "cat " + SCRIPT))).getAsJsonObject().get("stdout").getAsString());
        var lua = world.authorizedLua(TRUSTED);
        var outcomes = lua.submitAll(List.of("assert(file_read('" + SCRIPT + "') == 'return 42')",
                "file_write('" + SCRIPT + "', 'overwrite')", "workspace_shell('pwd')"));
        assertEquals(LuaOutcome.SUCCESS, outcomes.get(0).get(5, SECONDS));
        assertEquals(LuaOutcome.FAILED, outcomes.get(1).get(5, SECONDS));
        assertEquals(LuaOutcome.FAILED, outcomes.get(2).get(5, SECONDS));

        events.listener.onServerEvent(new PlayerLeft(viewer));
        assertFalse(server.resetContext(events).toCompletableFuture().get(5, SECONDS));
        events.listener.onServerEvent(new PlayerJoined(viewer));
        assertTrue(server.resetContext(events).toCompletableFuture().get(5, SECONDS));
        assertThrows(WorkspaceException.class, borrowed::checkOpen);
        assertEquals("same session", world.host().workspace().files().read("/tmp/shared"));
        assertEquals("return 42", JsonParser.parseString(model.execute("file_read",
                Map.of("path", SCRIPT))).getAsString());
        var stale = events.listener;
        stale.onServerEvent(new ServerStopping());
        stale.onServerEvent(new ServerStopping());
        assertNull(events.listener);
        assertThrows(McpException.class, () -> model.execute("file_write", WRITE));
        assertThrows(LuaException.class, () -> lua.submitAll(List.of("return true")));
        assertFalse(world.host().isActive());
    }

    @Test public void chatObservationAndExternalRegistriesCannotSeeOrDispatchWorkspaceAliases() {
        try (var world = AgentWorkspace.openCurrent(tools)) {
            var external = ConsoleMcpWiring.worldRegistry(null, getClass().getClassLoader(), type -> null);
            for (var policy : List.of(ToolCatalog.PUBLIC_CHAT, ToolCatalog.PUBLIC_OBSERVATION)) {
                var query = world.queryTools(policy);
                assertTrue(query.getSelection().getTools().isEmpty());
                assertThrows(McpException.class, () -> world.authorizedLua(policy));
                for (String name : List.of("file_write", "FILE-WRITE", "workspace_shell", "workspace:shell")) {
                    var args = name.startsWith("workspace")
                            ? Map.<String, Object>of("command", "echo no > " + SCRIPT) : WRITE;
                    assertNull(external.resolveMcpCall(name));
                    assertThrows(McpException.class, () -> query.getExecutor().execute(name, args));
                }
            }
            assertTrue(external.worldDefinitions().isEmpty());
            assertFalse(Files.exists(first.world().agentWorkspaceDirectory().resolve("lua/scripts/shared.lua")));
        }
    }

    @Test public void quickSwitchRevokesStaleCallbacksAndRestoresOnlyTheOriginalSave() {
        var old = new Events();
        var firstWorld = AgentWorkspace.openCurrent(tools);
        server.install(old, () -> firstWorld, AgentChat::silent);
        var stale = old.listener;
        var oldModel = firstWorld.queryTools(TRUSTED).getExecutor();
        oldModel.execute("file_write", WRITE);
        Storage.install(new StorageRoots(first.instance(), () -> temp.getRoot().toPath().resolve("second")));
        assertThrows(McpException.class, () -> oldModel.execute("file_write", WRITE));
        var other = new Events();
        var second = AgentWorkspace.openCurrent(tools);
        server.install(other, () -> second, AgentChat::silent);
        assertNull(old.listener);
        stale.onServerEvent(new PlayerJoined(viewer));
        stale.onServerEvent(new ServerStopping());
        assertNotNull(other.listener);
        assertFalse(server.resetContext(old).toCompletableFuture().join());
        assertThrows(McpException.class, () -> firstWorld.queryTools(TRUSTED));
        var model = second.queryTools(TRUSTED).getExecutor();
        assertThrows(McpException.class, () -> model.execute("file_read", Map.of("path", SCRIPT)));
        model.execute("file_write", Map.of("path", SCRIPT, "content", "other"));
        other.listener.onServerEvent(new ServerStopping());
        Storage.install(first);
        try (var reopened = AgentWorkspace.openCurrent(tools)) {
            assertEquals("return 42", JsonParser.parseString(reopened.queryTools(TRUSTED).getExecutor()
                    .execute("file_read", Map.of("path", SCRIPT))).getAsString());
        }
    }

    @Test public void failedConnectionAndPartialListenerRegistrationBothReleaseTheWorld() {
        var events = new Events();
        var firstWorld = AgentWorkspace.openCurrent(tools);
        assertThrows(IllegalArgumentException.class, () -> server.install(events, () -> firstWorld,
                workspace -> { throw new IllegalArgumentException("failed connect"); }));
        assertThrows(McpException.class, () -> firstWorld.queryTools(TRUSTED));
        var second = AgentWorkspace.openCurrent(tools);
        events.fail = true;
        assertThrows(IllegalArgumentException.class, () -> server.install(events, () -> second, AgentChat::silent));
        assertNull(events.listener);
        assertThrows(McpException.class, () -> second.queryTools(TRUSTED));
        events.fail = false;
        server.install(events, () -> AgentWorkspace.openCurrent(tools), AgentChat::silent);
        assertNotNull(events.listener);
        server.close();
        assertNull(events.listener);
    }

    private static final class Events implements ServerEvents {
        ServerEventListener listener;
        boolean fail;
        @Override public void add(ServerEventListener listener) {
            assertNull(this.listener);
            this.listener = listener;
            if (fail) throw new IllegalArgumentException("failed add");
        }

        @Override public void remove(ServerEventListener listener) {
            assertSame(listener, this.listener);
            this.listener = null;
        }
    }
}
