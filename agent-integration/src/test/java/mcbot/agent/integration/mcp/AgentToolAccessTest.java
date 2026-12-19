package mcbot.agent.integration.mcp;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import mcbot.agent.integration.workspace.WorkspaceBindings;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.exception.McpException;
import mcbot.platform.console.ConsoleMcpWiring;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.access.WorkspaceCaller;
import mcbot.workspace.session.WorkspaceSession;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Exercise the same policy and dispatch binding that the server installs for chat. */
public class AgentToolAccessTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test public void onlyAnAuthorizedQuestionCanUseCommandsAndWorkspaceTools() throws Exception {
        var instance = temporary.newFolder().toPath();
        var roots = new StorageRoots(() -> instance, () -> instance.resolve("world"));
        var commands = new ArrayList<String>();
        var scheduled = new ArrayList<String>();
        var session = new McpToolDispatcher.Session() {
            @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
                scheduled.add("tick");
                return CompletableFuture.supplyAsync(operation, Runnable::run);
            }

            @Override public Executor worker() {
                scheduled.add("worker");
                return Runnable::run;
            }
        };
        try (var workspace = WorkspaceSession.open(roots)) {
            var registry = ConsoleMcpWiring.agentRegistry(param -> {
                commands.add(param.getCommand());
                return ConsoleCommandResult.ok(List.of("accepted"), true);
            }, getClass().getClassLoader(), new WorkspaceBindings(workspace)::modelTool);
            try (var dispatcher = new McpToolDispatcher(registry, session)) {
                var snapshot = dispatcher.snapshot();
                assertEquals(9, snapshot.getTools().size());
                var script = "/lua/scripts/access.lua";
                for (var policy : List.of(ToolCatalog.PUBLIC_CHAT, ToolCatalog.PUBLIC_OBSERVATION)) {
                    var bound = AgentToolExecutor.bind(dispatcher, policy);
                    assertSame(snapshot, bound.getSelection().getSnapshot());
                    assertTrue(bound.getSelection().getTools().isEmpty());
                    for (String name : List.of("run_command", "RUN:COMMAND", "run_commnad",
                            "file_write", "FILE-WRITE", "file_wirte", "workspace_shell", "workspace:shell")) {
                        Map<String, Object> args = name.toLowerCase().startsWith("file")
                                ? Map.of("path", script, "content", "bad") : Map.of("command", "list");
                        assertEquals(PublicToolIssue.UNAVAILABLE, bound.getExecutor().executePublic(name, args).getIssue());
                        assertThrows(McpException.class, () -> bound.getExecutor().execute(name, args));
                    }
                }
                assertTrue(scheduled.isEmpty());
                assertTrue(commands.isEmpty());
                assertTrue(workspace.files(WorkspaceCaller.MODEL).list("/lua/scripts").isEmpty());

                var direct = AgentToolExecutor.bind(dispatcher, new ToolPolicyParam(false, false, false));
                assertEquals(9, direct.getSelection().getTools().size());
                var executor = direct.getExecutor();
                var receipt = executor.executePublic("run_commnad", Map.of("command", "list"));
                assertNull(receipt.getIssue());
                assertEquals("run_command", receipt.getResolvedName());
                assertEquals(List.of("list"), commands);
                executor.execute("FILE-WRITE", Map.of("path", script, "content", "return 42"));
                assertTrue(executor.execute("workspace:shell", Map.of("command", "cat " + script)).contains("return 42"));
                assertEquals("return 42", workspace.files(WorkspaceCaller.LUA).read(script));
                dispatcher.refresh(() -> registry);
                assertEquals(PublicToolIssue.CATALOG_CHANGED, executor.executePublic("run_command",
                        Map.of("command", "list")).getIssue());
                assertThrows(McpException.class, () -> executor.execute("file_write", Map.of("path", script, "content", "bad")));
                assertEquals(List.of("tick", "worker", "worker"), scheduled);
            }
        }
    }
}
