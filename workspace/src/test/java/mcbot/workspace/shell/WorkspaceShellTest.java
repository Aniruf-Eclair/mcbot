package mcbot.workspace.shell;

import static mcbot.workspace.access.WorkspaceCaller.LUA;
import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.session.WorkspaceSession;
import mcbot.workspace.shell.constant.ShellLimits;
import mcbot.workspace.shell.domain.ShellParam;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class WorkspaceShellTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private Path root;
    private WorkspaceSession session;
    private WorkspaceFiles files;
    private WorkspaceShell shell;

    @Before public void open() throws IOException {
        root = folder.newFolder().toPath();
        session = WorkspaceSession.openWorld(root);
        files = session.files(MODEL);
        shell = new WorkspaceShell(files, "/sandbox");
    }

    @After public void close() {
        session.close();
    }

    private String run(String command) {
        return shell.run(new ShellParam(command)).getStdout();
    }

    private void rejected(String code, String command) {
        var error = assertThrows(command, WorkspaceException.class, () -> run(command));
        assertEquals(command, "workspace." + code, error.getCode());
    }

    @Test public void commandsUseTheSameVirtualPathsOnDiskAndInMemory() {
        assertEquals("/sandbox\n", run("pwd"));
        for (String mount : List.of("/sandbox", "/tmp")) {
            run("cd " + mount);
            run("mkdir -p 'a b'/sub");
            run("cd a\\ b");
            String cwd = mount + "/a b";
            assertEquals(cwd + "\n", run("pwd"));
            run("touch x");
            run("echo '甲|乙>丙' \"blue fish\" > x");
            run("echo 'two blue' >>x");
            run("echo -n three>>x");
            run("touch x");
            assertEquals("甲|乙>丙 blue fish\ntwo blue\nthree", run("cat x"));
            assertEquals("甲|乙>丙 blue fish\n", run("head -n 1 x"));
            assertEquals("three", run("tail -n 1 x"));
            assertEquals("2\ntwo blue\n", run("echo '2\ntwo blue'"));
            assertEquals("2:two blue\n", run("grep -n 'two blue' x"));
            assertEquals(Integer.valueOf(1), shell.run(new ShellParam("grep missing x")).getExitCode());
            assertEquals("6\n", run("wc -w x"));
            assertEquals("1 1 4\n", run("echo 鱼|wc"));
            assertEquals("2\n", run("cat <x|grep blue|wc -l"));
            run("cat x | head -n 2 | tail -n 1 | grep blue > 'sub/a.lua'");
            assertEquals("two blue\n", run("cat sub/a.lua"));
            assertEquals("9\n", run("wc -c < sub/a.lua"));
            run("cp sub/a.lua sub/b");
            run("mv sub/b sub/c.lua");
            assertEquals(cwd + "/sub/a.lua\n" + cwd + "/sub/c.lua\n", run("find . -name '*.lua'"));
            run("rm sub/c.lua");
            assertEquals(cwd + "/sub/a.lua\n", run("ls sub"));
            assertEquals("two blue\n", run("cat sub/a.lua"));
        }
    }

    @Test public void emptyAndLiteralArgumentsRemainData() {
        assertEquals("\n", run("echo '' | tail"));
        assertEquals("\nline\n", run("echo '\nline' | tail -n 2"));
        assertEquals("line\n", run("echo '\nline' | tail -n 1"));
        assertEquals("", run("echo line | tail -n 0"));
        assertEquals("", run("echo line | head -n 0"));
        assertEquals("a\"b;\n", run("echo \"a\\\"b;\""));
        assertEquals("a.b\n", run("echo 'a.b\nacb' | grep '.'"));
        assertEquals("$(pwd) | >\n", run("echo '$(pwd)' '|' \">\""));
    }

    @Test public void invalidSyntaxAndUnknownCommandsCannotRunHostOperations() {
        for (String bad : List.of("", " ", "||", "pwd|", "echo 'abc", "a\\", "echo ok; pwd", "pwd && pwd",
                "echo $(pwd)", "echo hi >a >b", "echo hi >>>a", "echo hi >a | wc", "pwd >",
                "cat | cat <in", "pwd\nrm x", "echo hi | rm missing", "head -n -2", "rm -rf x")) {
            rejected("syntax", bad);
        }
        assertEquals(List.of(), files.list("/sandbox"));
        rejected("command", "/bin/sh");
        rejected("command", "env");
        rejected("invalid", "cat ../x");
        rejected("invalid", "cat 'C:\\secret'");
        rejected("denied", "cat /etc/passwd");
        rejected("denied", "echo no > /context/private");
        rejected("denied", "cat < /context-history/secret");
        rejected("denied", "find /shared");
        rejected("denied", "cd /context");
        assertEquals("/sandbox\n", run("pwd"));
    }

    @Test public void closeAndReadOnlyGrantsAreEnforcedEvenOnRedirects() {
        run("echo saved >/lua/scripts/code.lua");
        shell = new WorkspaceShell(session.files(LUA), "/lua/scripts");
        assertEquals("saved\n", run("cat code.lua"));
        for (String write : List.of("touch code.lua", "echo edit >> code.lua", "rm code.lua", "mkdir child",
                "echo edit >code.lua", "cp code.lua other", "mv code.lua other")) {
            rejected("denied", write);
        }
        assertEquals("saved\n", files.read("/lua/scripts/code.lua"));
        session.close();
        rejected("closed", "pwd");
        rejected("closed", "echo hi");
    }

    @Test public void appendPreservesExistingBytesAndLimitsCombinedSize() throws IOException {
        var path = root.resolve("sandbox/bytes");
        Files.write(path, new byte[] {-1, -2});
        run("touch bytes");
        run("echo -n x >> bytes");
        assertArrayEquals(new byte[] {-1, -2, 'x'}, Files.readAllBytes(path));
        files.write(new WriteParam("/tmp/full", "x".repeat(WorkspaceFiles.MAX_FILE_BYTES)));
        rejected("limit", "echo x >> /tmp/full");
        assertEquals(Long.valueOf(WorkspaceFiles.MAX_FILE_BYTES), files.stat("/tmp/full").getSize());
        rejected("limit", "cat /tmp/full /tmp/full > /tmp/result");
        assertEquals(List.of("/tmp/full"), files.list("/tmp"));
    }

    @Test public void boundOutputWorkAndElapsedTime() {
        files.write(new WriteParam("/tmp/data", "甲".repeat(ShellLimits.MAX_OUTPUT_BYTES / 2)));
        rejected("limit", "cat /tmp/data");
        rejected("limit", "echo " + "a".repeat(ShellLimits.MAX_COMMAND_CHARS));
        rejected("limit", "pwd" + "|cat".repeat(ShellLimits.MAX_STAGES));
        for (int i = 0; i < ShellLimits.MAX_OPERATIONS; i++) files.write(new WriteParam("/tmp/" + i, ""));
        rejected("limit", "find /tmp");
        var clock = new AtomicLong();
        shell = new WorkspaceShell(files, "/sandbox", () -> clock.getAndAdd(3_000_000_000L));
        rejected("timeout", "echo hi >late");
        assertTrue(files.list("/sandbox").isEmpty());
    }
}
