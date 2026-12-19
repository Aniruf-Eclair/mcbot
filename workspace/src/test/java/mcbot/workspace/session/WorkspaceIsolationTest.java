package mcbot.workspace.session;

import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static mcbot.workspace.enums.WorkspaceScope.WORLD;
import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.mount.domain.MountSpec;
import mcbot.workspace.mount.domain.WorkspaceOptions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class WorkspaceIsolationTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private StorageRoots roots;
    private Path workspace;
    private Path sandbox;
    private Path other;
    private Path catalog;

    @Before
    public void setup() throws IOException {
        Path game = folder.newFolder("instance").toPath();
        roots = new StorageRoots(() -> game, () -> game.resolve("saves/one"));
        workspace = roots.world().agentWorkspaceDirectory();
        sandbox = workspace.resolve("sandbox");
        other = Files.createDirectories(game.resolve("saves/two/mcbot-workspace"));
        catalog = Files.writeString(Files.createDirectory(roots.instance().jsonTableDirectory())
                .resolve("agent_catalog.json"), "fixture");
    }

    @Test
    public void normalizedNamesAndPhysicalAliasesCannotBeRegisteredTwice() {
        for (String name : List.of("/lua", "/Lua/./SCRIPTS", "/sandbox//new", "/tmp", "/context-history/old")) {
            conflict(name, "new");
        }
        for (String path : List.of("lua", "Lua//scripts", "context/./archive", "CONTEXT-HISTORY", "sandbox/other")) {
            conflict("/another", path);
        }
        for (String path : List.of(".", "../a", "/context", "d:/name", "x\\other", "context.", "CON")) {
            assertThrows(WorkspaceException.class, () -> open("/new", path));
        }
        assertFalse(Files.exists(workspace));
    }

    private void conflict(String name, String path) {
        var failure = assertThrows(WorkspaceException.class, () -> open(name, path));
        assertEquals("workspace.conflict", failure.getCode());
    }

    private void open(String name, String path) {
        var mount = new MountSpec(name, WORLD, path, "another", Map.of());
        WorkspaceSession.open(roots, new WorkspaceOptions(Map.of(), List.of(mount))).close();
    }

    @Test
    public void pathsAreVirtualAndTraversalCannotCreateAnyParents() throws IOException {
        try (var session = WorkspaceSession.open(roots)) {
            var files = session.files(MODEL);
            for (String path : List.of(catalog.toString(), other.toString(), "/mcbot-data/agent_catalog.json",
                    "/serverconfig/mcbot-server.toml", "/sandbox/../context", "/sandbox/new/../file",
                    "/sandbox/../lua/scripts/main", "/sandbox/C:foo", "C:\\outside", "//host/share", "/etc/passwd",
                    "/sandbox/..\\context", "/tmp/path\u0000", "relative", "/sandbox/file:stream", "/sandbox/NUL")) {
                var error = assertThrows(WorkspaceException.class, () -> files.read(path));
                assertFalse(error.getMessage().contains(workspace.toString()));
                assertThrows(WorkspaceException.class, () -> files.write(new WriteParam(path, "bad")));
                assertThrows(WorkspaceException.class, () -> files.list(path));
                assertThrows(WorkspaceException.class, () -> files.mkdir(path));
            }
            assertFalse(Files.exists(sandbox.resolve("new")));
            assertEquals("fixture", Files.readString(catalog));
            assertEquals(List.of(), files.list("/sandbox"));
        }
    }

    @Test
    public void linksCannotReadEditMoveDeleteOrListOtherMountsAndSaves() throws IOException {
        try (var session = WorkspaceSession.open(roots)) {
            var files = session.files(MODEL);
            files.write(new WriteParam("/sandbox/ok", "unchanged"));
            Files.createSymbolicLink(sandbox.resolve("redirect"), other);
            Files.createSymbolicLink(sandbox.resolve("dangling"), other.resolve("missing"));
            Files.createSymbolicLink(sandbox.resolve("alias"), catalog);
            if (catalog.getFileSystem().supportedFileAttributeViews().contains("unix")) {
                Files.createLink(sandbox.resolve("hard"), catalog);
                assertThrows(WorkspaceException.class, () -> files.read("/sandbox/hard"));
                assertThrows(WorkspaceException.class, () -> files.write(new WriteParam("/sandbox/hard", "bad")));
            }
            for (String path : List.of("/sandbox/redirect", "/sandbox/redirect/new/file", "/sandbox/dangling", "/sandbox/alias")) {
                assertThrows(WorkspaceException.class, () -> files.list(path));
                assertThrows(WorkspaceException.class, () -> files.read(path));
                assertThrows(WorkspaceException.class, () -> files.write(new WriteParam(path, "bad")));
                assertThrows(WorkspaceException.class, () -> files.rename(new RenameParam("/sandbox/ok", path)));
                assertThrows(WorkspaceException.class, () -> files.rename(new RenameParam(path, "/sandbox/new")));
                assertThrows(WorkspaceException.class, () -> files.delete(path));
            }
            assertEquals(List.of("/sandbox/ok"), files.list("/sandbox"));
            assertEquals("unchanged", files.read("/sandbox/ok"));
            assertEquals("fixture", Files.readString(catalog));
            assertFalse(Files.exists(other.resolve("new")));
            assertFalse(Files.exists(other.resolve("missing")));
        }
    }

    @Test
    public void aRedirectedSavesAncestorCannotInitializeAWorkspaceInAnotherDirectory() throws IOException {
        Path game = roots.instance().gameDirectory();
        Files.createSymbolicLink(game.resolve("linked-saves"), other);
        var redirected = new StorageRoots(roots.instance(), () -> game.resolve("linked-saves/save"));
        assertThrows(WorkspaceException.class, () -> WorkspaceSession.open(redirected));
        assertFalse(Files.exists(other.resolve("save")));
        var overlapping = new StorageRoots(roots.instance(), () -> roots.instance().workspaceDirectory().resolve("save"));
        assertThrows(WorkspaceException.class, () -> WorkspaceSession.open(overlapping));
        assertFalse(Files.exists(roots.instance().workspaceDirectory()));
    }

    @Test
    public void redirectsAtRootMountAndHistoryAreRejectedAtOpenAndOnEveryAccess() throws IOException {
        Files.createDirectories(workspace.getParent());
        Files.createSymbolicLink(workspace, other);
        assertThrows(WorkspaceException.class, () -> WorkspaceSession.open(roots));
        assertFalse(Files.exists(other.resolve("sandbox")));
        Files.delete(workspace);
        try (var session = WorkspaceSession.open(roots)) {
            var agent = session.moduleFiles("agent");
            agent.append(new WriteParam("/context/log", "safe"));
            Files.createSymbolicLink(workspace.resolve("context-history"), other);
            assertThrows(WorkspaceException.class, () -> agent.archive(new RenameParam("/context", "/context-history/one")));
            assertEquals("safe", agent.read("/context/log"));
            Files.delete(workspace.resolve("context-history"));
            Files.delete(sandbox);
            Files.createSymbolicLink(sandbox, other);
            assertThrows(WorkspaceException.class, () -> WorkspaceSession.open(roots));
            assertThrows(WorkspaceException.class, () -> session.files(MODEL).write(new WriteParam("/sandbox/x", "bad")));
            assertFalse(Files.exists(other.resolve("x")));
            Files.delete(sandbox);
            Files.move(workspace, workspace.resolveSibling("old"));
            Files.createSymbolicLink(workspace, other);
            assertThrows(WorkspaceException.class, () -> agent.append(new WriteParam("/context/log", "bad")));
            assertFalse(Files.exists(other.resolve("context")));
        }
    }
}
