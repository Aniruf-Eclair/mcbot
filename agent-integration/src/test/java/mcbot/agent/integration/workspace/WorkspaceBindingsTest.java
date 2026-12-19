package mcbot.agent.integration.workspace;

import static mcbot.workspace.access.WorkspaceCaller.LUA;
import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static mcbot.workspace.enums.WorkspaceAccess.READ;
import static mcbot.workspace.enums.WorkspaceAccess.READ_WRITE;
import static mcbot.workspace.enums.WorkspaceDirectory.LUA_SCRIPTS;
import static mcbot.workspace.enums.WorkspaceScope.OVERLAY;
import static org.junit.Assert.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import mcbot.McpToolContributions;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.lua.contrib.LuaToolContributions;
import mcbot.lua.exception.LuaException;
import mcbot.lua.runtime.RestrictedLuaRunner;
import mcbot.lua.task.LuaTaskQueue;
import mcbot.lua.task.LuaTaskQueues;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.mount.domain.MountSpec;
import mcbot.workspace.mount.domain.WorkspaceOptions;
import mcbot.workspace.session.WorkspaceSession;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class WorkspaceBindingsTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final ClassLoader loader = getClass().getClassLoader();
    private static final String SCRIPT = "/lua/scripts/example.lua";
    private ToolSelection authorized;
    private WorkspaceSession session;
    private WorkspaceBindings bindings;
    private McpToolDispatcher dispatcher;
    private Path root;
    private int guardedCalls;

    @Before public void setup() throws IOException {
        var game = folder.newFolder().toPath();
        var roots = new StorageRoots(() -> game, () -> game.resolve("world"));
        root = roots.world().agentWorkspaceDirectory();
        bind(WorkspaceSession.open(roots));
    }

    private void bind(WorkspaceSession current) {
        session = current;
        bindings = new WorkspaceBindings(current);
        var registry = McpToolContributions.load(loader).worldRegistry(bindings::modelTool,
                (entry, args) -> {
                    guardedCalls++;
                    return entry.invoke(args, ModJson.toMap(args));
                }, type -> null);
        dispatcher = new McpToolDispatcher(registry, new McpToolDispatcher.Session() {
            @Override public Executor worker() { return Runnable::run; }
            @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
                throw new AssertionError("Workspace tools must run on a worker");
            }
        });
        authorized = new ToolSelection(dispatcher.snapshot(), tool -> tool.getContributionGroup() == Group.WORKSPACE);
    }

    @After public void close() {
        dispatcher.close();
        session.close();
    }

    private JsonObject call(String name, Map<String, ?> args) {
        return dispatcher.callModel(authorized, name, args).result();
    }

    private JsonElement success(String name, Map<String, ?> args) {
        var result = call(name, args);
        assertFalse(result.toString(), result.has("isError"));
        return JsonParser.parseString(result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString());
    }

    private void failure(String code, String name, Map<String, String> args) {
        var result = call(name, args);
        assertTrue(result.toString(), result.get("isError").getAsBoolean());
        assertEquals(code, result.getAsJsonObject("_meta").getAsJsonObject("mcbot/error").get("code").getAsString());
        assertFalse(result.toString().contains(root.toString()));
    }

    @Test public void registeredToolsRequireAnExplicitSelectionAndAreAbsentFromExternalDiscoveryAndDispatch() {
        var snapshot = dispatcher.snapshot();
        assertEquals(Set.of("file_read", "file_list", "file_write", "file_stat", "file_mkdir", "file_delete",
                "file_rename", "workspace_shell"), snapshot.getTools().keySet());
        assertTrue(snapshot.getTools().values().stream().allMatch(tool -> tool.getContributionGroup() == Group.WORKSPACE));
        for (var tool : snapshot.getTools().values()) {
            var expected = switch (tool.getName()) {
                case "file_write" -> Set.of("path", "content");
                case "file_list" -> Set.of("path", "detailed");
                case "file_rename" -> Set.of("source", "destination");
                case "workspace_shell" -> Set.of("command");
                default -> Set.of("path");
            };
            assertEquals(tool.getName(), expected, ((Map<?, ?>) tool.getInputSchema().get("properties")).keySet());
        }
        assertEquals(8, authorized.getTools().size());
        assertEquals(0, dispatcher.catalog().size());
        for (String name : List.of("file_write", "FILE-WRITE", "workspace_shell", "workspace:shell")) {
            var arguments = name.toLowerCase().startsWith("file")
                    ? Map.of("path", SCRIPT, "content", "bad") : Map.of("command", "echo bad > " + SCRIPT);
            var denied = new ToolSelection(snapshot, tool -> false);
            assertTrue(denied.getTools().isEmpty());
            assertThrows(McpException.class, () -> dispatcher.callModel(denied, name, arguments));
            var external = new JsonObject();
            external.add("arguments", ModJson.toTree(arguments));
            assertTrue(dispatcher.call(external, name, null).result().get("isError").getAsBoolean());
        }
        assertEquals(0, guardedCalls);
        assertTrue(session.files(MODEL).list("/lua/scripts").isEmpty());
        assertTrue(success("FILE-WRITE", Map.of("path", SCRIPT, "content", "ok")).getAsBoolean());
        assertEquals(1, guardedCalls);
    }

    @Test public void overlaySourcesAreOptionalAndAllToolsUseTheSameVirtualPaths() throws Exception {
        close();
        Path game = folder.newFolder().toPath();
        var roots = new StorageRoots(() -> game, () -> game.resolve("world"));
        var mount = new MountSpec("/test/scripts", OVERLAY, "test/scripts", "test", Map.of(MODEL, READ_WRITE, LUA, READ));
        bind(WorkspaceSession.open(roots, new WorkspaceOptions(Map.of(), List.of(mount))));
        var runner = bindings.<Void>luaRunner(loader);
        var directory = mount.getPath();
        var path = directory + "/a.lua";
        success("file_write", Map.of("path", "/instance" + path, "content", "base"));
        assertEquals(path, success("file_list", Map.of("path", directory)).getAsJsonArray().get(0).getAsString());
        var detailed = Map.of("path", directory, "detailed", true);
        var row = success("file_list", detailed).getAsJsonArray().get(0).getAsJsonObject();
        assertEquals(path, row.get("path").getAsString());
        assertEquals("INSTANCE", row.get("source").getAsString());
        assertEquals("base", success("file_read", Map.of("path", path)).getAsString());
        success("workspace_shell", Map.of("command", "echo -n -local >> " + path));
        assertEquals("WORLD", success("file_list", detailed).getAsJsonArray().get(0)
                .getAsJsonObject().get("source").getAsString());
        assertEquals("WORLD", success("file_stat", Map.of("path", path)).getAsJsonObject().get("source").getAsString());
        assertEquals("base-local", script(runner, "return file_read(file_list('" + directory + "')[1])")
                .result().getAsString());
        assertEquals("failed", script(runner, "file_write('/instance" + path + "', 'bad')").status());
        success("file_delete", Map.of("path", path));
        assertEquals("base", script(runner, "return file_read('" + path + "')").result().getAsString());
        failure("workspace.denied", "file_read", Map.of("path", "/world/context/log"));
    }

    @Test public void mcpFileAndShellCallsUseTheSameBoundModelIdentity() {
        success("file_mkdir", Map.of("path", "/sandbox/tools"));
        success("file_write", Map.of("path", "/sandbox/tools/data", "content", "first\nsecond\n"));
        assertEquals("/sandbox/tools/data", success("file_list", Map.of("path", "/sandbox/tools"))
                .getAsJsonArray().get(0).getAsString());
        assertEquals(13, success("file_stat", Map.of("path", "/sandbox/tools/data"))
                .getAsJsonObject().get("size").getAsInt());
        success("workspace_shell", Map.of("command", "cd tools"));
        assertEquals("first\n", success("workspace_shell", Map.of("command", "cat data | head -n 1"))
                .getAsJsonObject().get("stdout").getAsString());
        success("file_rename", Map.of("source", "/sandbox/tools/data", "destination", "/sandbox/data"));
        success("file_delete", Map.of("path", "/sandbox/data"));
        failure("workspace.missing", "file_read", Map.of("path", "/sandbox/data"));
        failure("workspace.denied", "workspace_shell", Map.of("command", "cat /context/transcript.jsonl"));
        failure("workspace.denied", "file_write", Map.of("path", "/context/private", "content", "bad"));
        assertTrue(call("file_write", Map.of("caller", "agent", "path", "/context/private",
                "content", "bad")).get("isError").getAsBoolean());
        session.close();
        failure("workspace.closed", "workspace_shell", Map.of("command", "pwd"));
        failure("workspace.closed", "file_list", Map.of("path", "/"));
    }

    @Test public void noResolverMeansNoLiveTargets() {
        var mcp = McpToolContributions.load(loader).worldRegistry(type -> null,
                (entry, args) -> { throw new AssertionError(); }, type -> null);
        assertTrue(mcp.worldDefinitions().isEmpty());
        assertNull(mcp.resolveMcpCall("file_read"));
        var lua = LuaToolContributions.load(loader).worldRegistry(type -> null,
                (entry, args) -> { throw new AssertionError(); }, type -> null);
        assertTrue(lua.luaEntries().isEmpty());
        assertThrows(LuaException.class, () -> lua.callLuaTool("file_write", new JsonObject()));
    }

    private LuaTaskQueue.Snapshot script(RestrictedLuaRunner<Void> runner, String source) throws Exception {
        var result = new CompletableFuture<LuaTaskQueue.Snapshot>();
        try (var queue = LuaTaskQueues.serial(Map.of(), result::complete, runner, null, null)) {
            queue.submit(source, null);
            return result.get(5, TimeUnit.SECONDS);
        }
    }

    @Test public void defaultLuaSeesTheSavedTextButCannotModifyScriptsOrUseTheShell() throws Exception {
        var runner = bindings.<Void>luaRunner(loader);
        String source = "file_write('/tmp/should-not-exist','ran')\nreturn '鱼'";
        success("file_write", Map.of("path", SCRIPT, "content", source));
        assertEquals(source, Files.readString(root.resolve("lua/scripts/example.lua")));
        assertTrue(session.files(LUA).list("/tmp").isEmpty());
        assertEquals(6, bindings.luaRegistry(loader).luaEntries().size());
        var read = script(runner, "return file_read(file_list('/lua/scripts')[1])");
        assertEquals(read.error(), "completed", read.status());
        assertEquals(source, read.result().getAsString());
        var denied = script(runner, "file_write('" + SCRIPT + "', 'blocked')");
        assertEquals("failed", denied.status());
        assertTrue(denied.error(), denied.error().contains("workspace.denied"));
        assertEquals("failed", script(runner, "file_read('/context/transcript.jsonl')").status());
        assertEquals("failed", script(runner, "file_read('/tmp/a', 'agent')").status());
        assertEquals("failed", script(runner, "workspace_shell('pwd')").status());
        assertEquals("failed", script(null, "file_write('/tmp/x', 'public')").status());
        assertEquals("nil", script(null, "return type(file_read)").result().getAsString());
        assertEquals(source, success("file_read", Map.of("path", SCRIPT)).getAsString());
        session.close();
        assertTrue(script(runner, "return file_list('/')").error().contains("workspace.closed"));
    }

    @Test public void explicitGrantLetsLuaAndModelEditOneFileWithoutExecution() throws Exception {
        close();
        Path game = folder.newFolder().toPath();
        var roots = new StorageRoots(() -> game, () -> game.resolve("other"));
        bind(WorkspaceSession.open(roots, new WorkspaceOptions(Map.of(LUA_SCRIPTS, Map.of(LUA, READ_WRITE)), List.of())));
        var runner = bindings.<Void>luaRunner(loader);
        success("file_write", Map.of("path", SCRIPT, "content", "return 4"));
        var result = script(runner, "local p='" + SCRIPT + "'; file_write(p, file_read(p)..'2'); return file_read(p)");
        assertEquals(result.error(), "completed", result.status());
        assertEquals("return 42", success("file_read", Map.of("path", SCRIPT)).getAsString());
        assertEquals("return 42", session.moduleFiles("agent").read(SCRIPT));
        assertEquals("completed", script(runner, "file_mkdir('/tmp/d'); file_write('/tmp/d/a', 'v'); "
                + "file_rename('/tmp/d/a', '/tmp/b'); file_delete('/tmp/b')").status());
        assertTrue(session.files(MODEL).list("/tmp").isEmpty());
        var blocked = script(runner, "for i=1,65 do file_list('/tmp') end");
        assertTrue(blocked.error(), blocked.error().contains("call limit"));
        session.files(LUA).write(new WriteParam("/tmp/big", "v".repeat(1024 * 1024)));
        assertTrue(script(runner, "return file_read('/tmp/big')").error().contains("byte limit"));
    }
}
