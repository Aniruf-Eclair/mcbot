package mcbot.agent.workspace;

import mcbot.agent.AgentTest;

import static mcbot.workspace.shell.constant.ShellLimits.MAX_OUTPUT_BYTES;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.TextBlock;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.shell.domain.ShellParam;
import mcbot.workspace.shell.domain.ShellResult;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class WorkspaceCommandsTest extends AgentTest {
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private WorkspaceRoot root;
    private Path sandbox;

    @Before
    public void openWorkspace() throws IOException {
        var world = temporary.newFolder("world with spaces").toPath();
        root = WorkspaceRoot.open(world);
        sandbox = world.resolve("sandbox");
    }

    @After
    public void closeWorkspace() {
        root.close();
    }

    private ShellResult run(String command) {
        return root.commands().run(new ShellParam(command));
    }

    @Test
    public void startsInVirtualSandboxWithoutSourcingHostProfiles() throws IOException {
        root.files().write(new WriteParam("/sandbox/.bash_profile", "echo bad > unexpected"));
        assertEquals(0, run("echo created > note.txt").getExitCode().intValue());
        assertEquals("created", root.files().read("/sandbox/note.txt").strip());
        assertEquals("/sandbox\n", run("pwd").getStdout());
        assertEquals("/sandbox", run("pwd").getWorkingDirectory());
        assertFalse(Files.exists(sandbox.resolve("unexpected")));
    }

    @Test
    public void relativeTranscriptPathInShellAndFileToolsStaysInSandbox() throws IOException {
        var message = new Message("u1", "user", List.of(new TextBlock("private")));
        root.transcript().append(message);
        String shadow = "/sandbox/context/transcript.jsonl";
        assertThrows(WorkspaceException.class, () -> root.files().read(shadow));
        assertThrows(WorkspaceException.class, () -> run("cat /context/transcript.jsonl"));
        assertEquals(0, run("echo public > context/transcript.jsonl").getExitCode().intValue());
        assertEquals("public", root.files().read(shadow).strip());
        assertEquals(message.getContent(), root.transcript().load().get(0).getContent());
    }

    @Test
    public void hasNoHostCommandsEnvironmentOrCatalogAccess() {
        for (String command : List.of("env", "printenv OPENAI_API_KEY", "sh", "cmd.exe", "sleep 60",
                "cat /mcbot-data/agent_catalog.json", "cat ../agent_catalog.json")) {
            assertThrows(WorkspaceException.class, () -> run(command));
        }
    }

    @Test
    public void preservesVirtualStdoutAndNonzeroExitCode() {
        assertEquals("out\n", run("echo out").getStdout());
        var result = run("echo out | grep missing");
        assertTrue(result.getStdout().isEmpty());
        assertEquals(1, result.getExitCode().intValue());
    }

    @Test(timeout = 10_000)
    public void boundsTheCombinedOutputOfVirtualCommands() {
        String half = "x".repeat(MAX_OUTPUT_BYTES / 2);
        root.files().write(new WriteParam("/sandbox/half", half));
        assertEquals(half + half, run("cat half half").getStdout());
        assertEquals("workspace.limit",
                assertThrows(WorkspaceException.class, () -> run("cat half half half")).getCode());
    }

    @Test(timeout = 8_000)
    public void interruptedCommandStopsBeforeAnyWrite() {
        Thread.currentThread().interrupt();
        try {
            assertEquals("workspace.timeout",
                    assertThrows(WorkspaceException.class, () -> run("echo bad > unexpected")).getCode());
        } finally {
            Thread.interrupted();
        }
        assertFalse(Files.exists(sandbox.resolve("unexpected")));
    }

    @Test
    public void closedRootRejectsCommandsFromAnExistingHandle() {
        var commands = root.commands();
        root.close();
        assertThrows(WorkspaceException.class, () -> commands.run(new ShellParam("echo bad > unexpected")));
        assertFalse(Files.exists(sandbox.resolve("unexpected")));
    }

    @Test
    public void redirectedSandboxCannotRunCommands() throws IOException {
        Path context = Files.createDirectory(sandbox.resolveSibling("context"));
        Files.delete(sandbox);
        Files.createSymbolicLink(sandbox, context);
        assertThrows(WorkspaceException.class, () -> run("echo bad > unexpected"));
        assertFalse(Files.exists(context.resolve("unexpected")));
    }
}
