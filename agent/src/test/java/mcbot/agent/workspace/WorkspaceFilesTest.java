package mcbot.agent.workspace;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class WorkspaceFilesTest extends AgentTest {
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private Path area;
    private Path sandbox;
    private WorkspaceRoot root;
    private WorkspaceFiles files;

    @Before
    public void openWorkspace() throws IOException {
        area = temporary.newFolder("world").toPath().resolve("mcbot-workspace");
        sandbox = area.resolve("sandbox");
        root = WorkspaceRoot.open(area);
        files = root.files();
    }

    @After
    public void closeWorkspace() {
        root.close();
    }

    @Test
    public void listMoveEditAndDeleteLuaFilesWithoutReplacingOrRemovingDirectories() throws IOException {
        String source = "/sandbox/scripts/test.lua";
        String target = "/sandbox/scripts/lib/helper.lua";
        files.write(new WriteParam(source, "return '鱼'"));
        files.rename(new RenameParam(source, target));
        assertFalse(Files.exists(sandbox.resolve("scripts/test.lua")));
        assertEquals("return '鱼'", files.read(target));
        files.write(new WriteParam(target, "return 2"));
        files.write(new WriteParam(source, "return 1"));
        assertEquals(List.of("/sandbox/scripts"), files.list("/sandbox"));
        assertEquals(List.of("/sandbox/scripts/lib", source), files.list("/sandbox/scripts"));
        var collision = assertThrows(WorkspaceException.class, () -> files.rename(new RenameParam(source, target)));
        assertEquals("workspace.exists", collision.getCode());
        assertEquals("return 2", files.read(target));
        assertThrows(WorkspaceException.class, () -> files.delete("/sandbox/scripts/lib"));
        assertThrows(WorkspaceException.class,
                () -> files.rename(new RenameParam("/sandbox/scripts/lib", "/sandbox/moved")));
        files.delete(target);
        assertEquals(List.of(), files.list("/sandbox/scripts/lib"));
        assertThrows(WorkspaceException.class, () -> files.delete("/sandbox/scripts/lib"));
        assertEquals("return 1", files.read(source));
    }

    @Test
    public void directoryAndMutationOperationsCheckBothEndpointsAndRejectStaleHandles() throws IOException {
        String source = "/sandbox/ok.lua";
        files.write(new WriteParam(source, "safe"));
        Path other = temporary.newFolder("other").toPath();
        Path privateFile = Files.writeString(other.resolve("private"), "private");
        Files.createSymbolicLink(sandbox.resolve("other"), other);
        Files.createSymbolicLink(sandbox.resolve("alias"), Path.of("ok.lua"));
        assertEquals(List.of(source), files.list("/sandbox"));
        for (String invalid : List.of(privateFile.toString(), "/sandbox/../context", "/sandbox/other/private")) {
            assertThrows(WorkspaceException.class, () -> files.list(invalid));
            assertThrows(WorkspaceException.class, () -> files.rename(new RenameParam(invalid, source)));
            assertThrows(WorkspaceException.class, () -> files.rename(new RenameParam(source, invalid)));
            assertThrows(WorkspaceException.class, () -> files.delete(invalid));
        }
        assertThrows(WorkspaceException.class, () -> files.list("/sandbox/a/.."));
        assertThrows(WorkspaceException.class, () -> files.delete("/sandbox/alias"));
        assertThrows(WorkspaceException.class, () -> files.rename(new RenameParam("/sandbox/alias", "/sandbox/new")));
        assertThrows(WorkspaceException.class, () -> files.rename(new RenameParam(source, "/sandbox/alias")));
        assertEquals("private", Files.readString(privateFile));
        assertEquals("safe", files.read(source));
        root.close();
        assertThrows(WorkspaceException.class, () -> files.list("/sandbox"));
        assertThrows(WorkspaceException.class, () -> files.rename(new RenameParam(source, "/sandbox/new")));
        assertThrows(WorkspaceException.class, () -> files.delete(source));
    }

    @Test
    public void sandboxFilesSurviveReopenButHandlesDoNot() throws IOException {
        String note = "/sandbox/notes/today.txt";
        files.write(new WriteParam(note, "first version"));
        files.write(new WriteParam(note, "你好"));
        assertEquals("你好", Files.readString(sandbox.resolve("notes/today.txt")));
        root.close();
        assertThrows(WorkspaceException.class, () -> files.read(note));
        assertThrows(WorkspaceException.class, () -> files.write(new WriteParam(note, "stale")));
        try (WorkspaceRoot reopened = WorkspaceRoot.open(area)) {
            assertEquals("你好", reopened.files().read(note));
        }
    }

    @Test
    public void contextIsASiblingAndIdenticalRelativeNamesStayInSandbox() throws IOException {
        String history = "/sandbox/context/transcript.jsonl";
        Files.createDirectory(area.resolve("context"));
        Files.writeString(area.resolve("context/transcript.jsonl"), "private");
        assertThrows(WorkspaceException.class, () -> files.read(history));
        files.write(new WriteParam(history, "public"));
        assertEquals("public", files.read(history));
        assertEquals("private", Files.readString(area.resolve("context/transcript.jsonl")));
    }

    @Test
    public void eachResetRetiresOnlyAnExistingContextOutsideTheSandbox() throws IOException {
        Path history = area.resolve("context-history");
        files.write(new WriteParam("/sandbox/saved.lua", "return 3"));
        root.archiveContext();
        assertFalse(Files.exists(history));
        for (String checkpoint : List.of("first", "second")) {
            root.transcript().chatFiles().saveCheckpoint(checkpoint);
            root.archiveContext();
            assertFalse(Files.exists(area.resolve("context")));
        }
        var copies = new ArrayList<String>();
        try (var retired = Files.list(history)) {
            for (Path entry : retired.toList()) copies.add(Files.readString(entry.resolve("session-context.json")));
        }
        assertEquals(List.of("first", "second"), copies.stream().sorted().toList());
        assertEquals("return 3", files.read("/sandbox/saved.lua"));
        assertRejected("/context-history");
    }

    @Test
    public void rotationRejectsLinksAtEitherEndAndClosedHandles() throws IOException {
        Path other = temporary.newFolder("other").toPath();
        Path context = Files.createSymbolicLink(area.resolve("context"), other);
        assertThrows(IOException.class, root::archiveContext);
        Files.delete(context);
        root.transcript().chatFiles().saveCheckpoint("original");
        Files.createSymbolicLink(area.resolve("context-history"), other);
        assertThrows(IOException.class, root::archiveContext);
        assertEquals("original", root.transcript().chatFiles().checkpoint());
        try (var paths = Files.list(other)) {
            assertEquals(0L, paths.count());
        }
        root.close();
        assertThrows(IOException.class, root::archiveContext);
    }

    @Test
    public void rejectsAbsolutePathsAndParentSegmentsBeforeCreatingDirectories() {
        assertRejected(sandbox.resolve("inside.txt").toAbsolutePath().toString());
        assertRejected(area.resolve("context").resolve("outside.txt").toAbsolutePath().toString());
        assertRejected("/sandbox/../context/outside.txt");
        assertRejected("/sandbox/new/../inside.txt");
        assertFalse(Files.exists(sandbox.resolve("new")));
    }

    @Test
    public void evenLinksWithinTheSandboxAreRejected() throws IOException {
        Files.createDirectory(sandbox.resolve("notes"));
        Files.createSymbolicLink(sandbox.resolve("alias"), Path.of("notes"));
        assertRejected("/sandbox/alias/today");
        assertFalse(Files.exists(sandbox.resolve("notes/today")));
    }

    @Test
    public void rejectsLinksToContextAndOtherWorldEvenForNewFiles() throws IOException {
        Path context = Files.createDirectory(area.resolve("context"));
        Path history = Files.writeString(context.resolve("history"), "private");
        Path other = temporary.newFolder("other-world").toPath();
        Files.createSymbolicLink(sandbox.resolve("history"), history);
        Files.createSymbolicLink(sandbox.resolve("other"), other);
        assertRejected("/sandbox/history");
        assertRejected("/sandbox/other/new/file");
        assertFalse(Files.exists(other.resolve("new")));
        assertEquals("private", Files.readString(history));
    }

    @Test
    public void danglingLinkCannotCreateItsTargetOutsideSandbox() throws IOException {
        Path target = area.resolve("context").resolve("missing");
        Files.createSymbolicLink(sandbox.resolve("dangling"), target);
        assertThrows(WorkspaceException.class, () -> files.write(new WriteParam("/sandbox/dangling", "bad")));
        assertFalse(Files.exists(target));
    }

    @Test
    public void openingALinkedWorkspaceCannotInitializeAnotherWorld() throws IOException {
        Path other = temporary.newFolder("other").toPath();
        Path link = Files.createSymbolicLink(area.resolveSibling("linked"), other);
        assertThrows(WorkspaceException.class, () -> WorkspaceRoot.open(link));
        assertFalse(Files.exists(other.resolve("sandbox")));
    }

    @Test
    public void redirectedSandboxIsRejectedOnAccessAndOnOpen() throws IOException {
        Files.delete(sandbox);
        Files.createSymbolicLink(sandbox, area.resolve("context"));
        assertRejected("/sandbox/file");
        assertThrows(WorkspaceException.class, () -> WorkspaceRoot.open(area));
    }

    private void assertRejected(String path) {
        assertThrows(WorkspaceException.class, () -> files.read(path));
        assertThrows(WorkspaceException.class, () -> files.write(new WriteParam(path, "bad")));
    }
}
