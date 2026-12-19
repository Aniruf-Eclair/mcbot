package mcbot.workspace.session;

import static mcbot.workspace.access.WorkspaceCaller.LUA;
import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static mcbot.workspace.access.WorkspaceCaller.module;
import static mcbot.workspace.enums.WorkspaceAccess.READ;
import static mcbot.workspace.enums.WorkspaceAccess.READ_WRITE;
import static mcbot.workspace.enums.WorkspaceScope.INSTANCE;
import static mcbot.workspace.enums.WorkspaceScope.OVERLAY;
import static mcbot.workspace.enums.WorkspaceScope.WORLD;
import static mcbot.workspace.file.WorkspaceFiles.MAX_ENTRIES;
import static mcbot.workspace.file.WorkspaceFiles.MAX_FILE_BYTES;
import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import mcbot.platform.storage.Storage;
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.access.WorkspaceCaller;
import mcbot.workspace.enums.WorkspaceAccess;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.domain.FileEntry;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.mount.domain.MountSpec;
import mcbot.workspace.mount.domain.WorkspaceOptions;
import mcbot.workspace.shell.WorkspaceShell;
import mcbot.workspace.shell.domain.ShellParam;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class WorkspaceOverlayTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static final String DIRECTORY = "/test/scripts";
    private static final String FILE = DIRECTORY + "/a.lua";
    private static final String BASE = "/instance" + FILE;
    private static final String LOCAL = "/world" + FILE;
    private static final MountSpec SCRIPTS = new MountSpec(DIRECTORY, OVERLAY, "test/scripts", "test",
            Map.of(MODEL, READ_WRITE, LUA, READ));
    private static final WorkspaceOptions OPTIONS = new WorkspaceOptions(Map.of(), List.of(SCRIPTS));

    private StorageRoots roots;
    private Path instance;
    private Path world;

    @Before public void setup() throws IOException {
        var game = folder.newFolder().toPath();
        roots = new StorageRoots(() -> game, () -> game.resolve("saves/one"));
        instance = roots.instance().workspaceDirectory().resolve("test/scripts");
        world = roots.world().agentWorkspaceDirectory().resolve("test/scripts");
    }

    @Test public void oneDeclarationReservesItsNameBothDiskLocationsAndTheExplicitRoutes() {
        for (var other : List.of(SCRIPTS,
                new MountSpec(DIRECTORY, WORLD, "else", "other", Map.of()),
                new MountSpec("/test", INSTANCE, "else", "other", Map.of()),
                new MountSpec("/Test//scripts/child", WORLD, "else", "test", Map.of()),
                new MountSpec("/another", INSTANCE, "Test/./scripts", "test", Map.of()),
                new MountSpec("/another", WORLD, "test/scripts/child", "test", Map.of()),
                new MountSpec("/another", OVERLAY, "test", "test", Map.of()),
                new MountSpec("/another", OVERLAY, "lua/modules", "test", Map.of()),
                new MountSpec("/another", OVERLAY, "context", "test", Map.of()),
                new MountSpec("/World/./test/scripts", INSTANCE, "else", "test", Map.of()),
                new MountSpec("/instance", WORLD, "else", "other", Map.of()))) {
            conflict(other, SCRIPTS);
            conflict(SCRIPTS, other);
        }
        conflict(new MountSpec(DIRECTORY, WORLD, "first", "test", Map.of()),
                new MountSpec(DIRECTORY, INSTANCE, "second", "test", Map.of()));
        assertFalse(Files.exists(roots.instance().workspaceDirectory()));
        assertFalse(Files.exists(roots.world().agentWorkspaceDirectory()));
    }

    private void conflict(MountSpec first, MountSpec second) {
        rejected("conflict", () -> WorkspaceSession.open(roots,
                new WorkspaceOptions(Map.of(), List.of(first, second))).close());
    }

    @Test public void mergedNamesAreSortedNestedAndReportOnlyTheWinningPhysicalLayer() throws IOException {
        try (var session = WorkspaceSession.open(roots, OPTIONS)) {
            var files = session.files(MODEL);
            assertTrue(files.listDetailed(DIRECTORY).isEmpty());
            assertNull(files.stat("/test").getSource());
            files.write(new WriteParam(BASE, "base"));
            assertEquals(INSTANCE, files.stat(DIRECTORY).getSource());
            assertEquals("base", files.read(FILE));
            rejected("missing", () -> files.read(LOCAL));
            files.write(new WriteParam("/instance" + DIRECTORY + "/sub/z", "z"));
            files.write(new WriteParam("/instance" + DIRECTORY + "/b", "b"));
            files.write(new WriteParam(DIRECTORY + "/sub/a", "a"));
            files.write(new WriteParam(FILE, "world"));
            assertEquals("base", Files.readString(instance.resolve("a.lua")));
            assertEquals("world", Files.readString(world.resolve("a.lua")));
            assertEquals("world", files.read(LOCAL));
            assertEquals("world", files.read(FILE));
            assertEquals(WORLD, files.stat(FILE).getSource());
            assertEquals(List.of(FILE, DIRECTORY + "/b", DIRECTORY + "/sub"), files.list(DIRECTORY));
            assertEquals(List.of(new FileEntry(FILE, WORLD), new FileEntry(DIRECTORY + "/b", INSTANCE),
                    new FileEntry(DIRECTORY + "/sub", WORLD)), files.listDetailed(DIRECTORY));
            assertEquals(List.of(new FileEntry(DIRECTORY + "/sub/a", WORLD),
                    new FileEntry(DIRECTORY + "/sub/z", INSTANCE)), files.listDetailed(DIRECTORY + "/sub"));
            assertEquals(List.of(new FileEntry("/world" + DIRECTORY, WORLD)), files.listDetailed("/world/test"));
            assertEquals(List.of(LOCAL, "/world" + DIRECTORY + "/sub"), files.list("/world" + DIRECTORY));
            files.write(new WriteParam(BASE, "base2"));
            assertEquals("world", files.read(FILE));
            files.delete(FILE);
            assertEquals("base2", files.read(FILE));
            assertEquals(INSTANCE, files.stat(FILE).getSource());
        }
    }

    @Test public void copyOnAppendAndTouchPreserveTheOriginalAndEnforceCombinedSize() throws IOException {
        try (var session = WorkspaceSession.open(roots, OPTIONS)) {
            var files = session.files(MODEL);
            var shell = new WorkspaceShell(files, DIRECTORY);
            files.write(new WriteParam(BASE, "甲"));
            shell.run(new ShellParam("touch a.lua"));
            assertEquals("甲", files.read(LOCAL));
            files.delete(FILE);
            shell.run(new ShellParam("echo -n 乙 >> a.lua"));
            assertEquals("甲乙", files.read(LOCAL));
            assertEquals("甲", files.read(BASE));
            files.delete(FILE);
            files.write(new WriteParam(BASE, "x".repeat(MAX_FILE_BYTES)));
            rejected("limit", () -> files.appendText(new WriteParam(FILE, "x")));
            assertFalse(Files.exists(world.resolve("a.lua")));
        }
    }

    @Test public void malformedTextFailsInPlaceWithoutFallbackOrCopying() throws IOException {
        try (var session = WorkspaceSession.open(roots, OPTIONS)) {
            var files = session.files(MODEL);
            files.write(new WriteParam(BASE, "base"));
            files.mkdir(DIRECTORY);
            byte[] broken = {-1, -2};
            Path upper = Files.write(world.resolve("a.lua"), broken);
            for (String path : List.of(FILE, LOCAL)) {
                rejected("io", () -> files.read(path));
                rejected("io", () -> files.appendText(new WriteParam(path, "bad")));
            }
            assertArrayEquals(broken, Files.readAllBytes(upper));
            assertEquals("base", files.read(BASE));
            files.delete(FILE);
            Files.write(instance.resolve("a.lua"), broken);
            rejected("io", () -> files.read(FILE));
            rejected("io", () -> files.appendText(new WriteParam(FILE, "")));
            assertFalse(Files.exists(upper));
            assertArrayEquals(broken, Files.readAllBytes(instance.resolve("a.lua")));
        }
    }

    @Test public void renameAndDeleteCannotImplicitlyMutateTheInstance() {
        try (var session = WorkspaceSession.open(roots, OPTIONS)) {
            var files = session.files(MODEL);
            String target = DIRECTORY + "/target";
            files.write(new WriteParam(BASE, "base"));
            rejected("missing", () -> files.rename(new RenameParam(FILE, target)));
            rejected("missing", () -> files.delete(FILE));
            rejected("denied", () -> files.rename(new RenameParam(BASE, target)));
            files.write(new WriteParam(target, "other"));
            rejected("exists", () -> files.rename(new RenameParam(target, FILE)));
            files.write(new WriteParam(LOCAL, "local"));
            files.rename(new RenameParam(FILE, target + "2"));
            assertEquals("local", files.read(target + "2"));
            assertEquals("base", files.read(FILE));
            files.rename(new RenameParam(BASE, BASE + "2"));
            rejected("missing", () -> files.read(FILE));
            assertEquals("base", files.read(FILE + "2"));
            files.delete(BASE + "2");
            rejected("missing", () -> files.read(FILE + "2"));
        }
    }

    @Test public void ownerAndFrozenGrantsApplyAtEveryLayerAndToParentDiscovery() {
        var grants = new HashMap<WorkspaceCaller, WorkspaceAccess>();
        grants.put(LUA, READ);
        var visible = new MountSpec(DIRECTORY, OVERLAY, "test/scripts", "test", grants);
        var hidden = new MountSpec("/test/private", OVERLAY, "test/private", "test", Map.of());
        try (var session = WorkspaceSession.open(roots, new WorkspaceOptions(Map.of(), List.of(visible, hidden)))) {
            grants.put(MODEL, READ_WRITE);
            grants.put(LUA, READ_WRITE);
            var owner = session.moduleFiles("test");
            var lua = session.files(LUA);
            var model = session.files(MODEL);
            owner.write(new WriteParam(BASE, "base"));
            owner.write(new WriteParam(FILE, "local"));
            assertEquals(List.of("/lua", "/sandbox", "/tmp"), model.list("/"));
            for (String prefix : List.of("", "/world", "/instance")) {
                String path = prefix + FILE;
                assertEquals(List.of(prefix + DIRECTORY), lua.list(prefix + "/test"));
                assertEquals(prefix.equals("/instance") ? "base" : "local", lua.read(path));
                rejected("denied", () -> lua.appendText(new WriteParam(path, "bad")));
                rejected("denied", () -> lua.delete(path));
                rejected("denied", () -> lua.listDetailed(prefix + "/test/private"));
                rejected("denied", () -> model.listDetailed(prefix + "/test"));
                rejected("denied", () -> model.stat(path));
                rejected("denied", () -> model.read(path));
                rejected("denied", () -> model.write(new WriteParam(path, "bad")));
                rejected("denied", () -> model.mkdir(prefix + "/test"));
            }
            rejected("denied", () -> model.list("/instance"));
            rejected("denied", () -> model.list("/world"));
            rejected("denied", () -> model.read("/world/context/log"));
            rejected("denied", () -> model.read("/instance/lua/modules/lib"));
            rejected("denied", () -> owner.append(new WriteParam(BASE, "private append")));
        }
    }

    @Test public void unsafeWorldEntriesShadowInstanceNamesEvenWhenHiddenFromLists() throws IOException {
        try (var session = WorkspaceSession.open(roots, OPTIONS)) {
            var files = session.files(MODEL);
            files.write(new WriteParam(BASE, "base"));
            files.write(new WriteParam(DIRECTORY + "/ok", "ok"));
            Path local = world.resolve("a.lua");
            Files.createSymbolicLink(local, world.resolve("missing"));
            rejected("denied", () -> files.read(FILE));
            rejected("denied", () -> files.stat(FILE));
            rejected("denied", () -> files.appendText(new WriteParam(FILE, "bad")));
            rejected("denied", () -> files.write(new WriteParam(FILE, "bad")));
            assertEquals(List.of(DIRECTORY + "/ok"), files.list(DIRECTORY));
            Files.delete(local);
            Files.createSymbolicLink(local, instance);
            rejected("denied", () -> files.read(FILE + "/a.lua"));
            rejected("denied", () -> files.list(FILE));
            assertEquals("base", files.read(BASE));
            Files.delete(local);
            var root = roots.world().agentWorkspaceDirectory();
            Files.move(root, root.resolveSibling("old"));
            rejected("io", () -> files.read(FILE));
            rejected("io", () -> files.stat(FILE));
            rejected("io", () -> files.list(DIRECTORY));
            rejected("io", () -> files.appendText(new WriteParam(FILE, "bad")));
            assertEquals("base", files.read(BASE));
        }
    }

    @Test public void unreadableWorldDirectoryIsNotAnEmptyLayer() throws IOException {
        org.junit.Assume.assumeTrue(world.getFileSystem().supportedFileAttributeViews().contains("posix"));
        try (var session = WorkspaceSession.open(roots, OPTIONS)) {
            var files = session.files(MODEL);
            files.write(new WriteParam(BASE, "base"));
            files.write(new WriteParam(LOCAL, "world"));
            var permissions = Files.getPosixFilePermissions(world);
            try {
                Files.setPosixFilePermissions(world, Set.of());
                org.junit.Assume.assumeFalse(Files.isReadable(world));
                rejected("io", () -> files.read(FILE));
                rejected("io", () -> files.stat(FILE));
                rejected("io", () -> files.list(DIRECTORY));
                rejected("io", () -> files.appendText(new WriteParam(FILE, "bad")));
                assertEquals("base", files.read(BASE));
            } finally {
                Files.setPosixFilePermissions(world, permissions);
            }
            assertEquals("world", files.read(FILE));
        }
    }

    @Test public void wrongTypesAndOversizeWorldFilesNeverFallThrough() throws IOException {
        try (var session = WorkspaceSession.open(roots, OPTIONS)) {
            var files = session.files(MODEL);
            files.write(new WriteParam(BASE, "base"));
            files.mkdir(FILE);
            assertTrue(files.stat(FILE).isDirectory());
            assertTrue(files.list(FILE).isEmpty());
            assertEquals("base", files.read(BASE));
            rejected("invalid", () -> files.read(FILE));
            rejected("invalid", () -> files.appendText(new WriteParam(FILE, "bad")));
            files.mkdir(FILE + "/sub");
            files.appendText(new WriteParam(FILE + "/sub/local", "world"));
            assertEquals(List.of(FILE + "/sub/local"), files.list(FILE + "/sub"));
            assertEquals("base", files.read(BASE));
            files.write(new WriteParam(BASE + "2/child", "base child"));
            files.write(new WriteParam(FILE + "2", "upper file"));
            rejected("io", () -> files.read(FILE + "2/child"));
            rejected("io", () -> files.stat(FILE + "2/child"));
            rejected("io", () -> files.list(FILE + "2"));
            files.write(new WriteParam(BASE + "3", "base"));
            Files.write(world.resolve("a.lua3"), new byte[MAX_FILE_BYTES + 1]);
            rejected("limit", () -> files.read(FILE + "3"));
            rejected("limit", () -> files.appendText(new WriteParam(FILE + "3", "")));
            assertEquals("base", files.read(BASE + "3"));
        }
    }

    @Test public void mergedDirectoryEnforcesTheExistingEntryBudget() throws IOException {
        try (var session = WorkspaceSession.open(roots, OPTIONS)) {
            Files.createDirectories(instance);
            Files.createDirectories(world);
            for (int i = 0; i <= MAX_ENTRIES; i++) {
                Files.createFile((i % 2 == 0 ? instance : world).resolve("entry-" + i));
            }
            rejected("limit", () -> session.files(MODEL).listDetailed(DIRECTORY));
        }
    }

    @Test public void worldsShareOnlyTheInstanceAndOldHandlesAreRevokedIndependently() {
        Storage.install(roots);
        try (var first = WorkspaceSession.openCurrent(OPTIONS)) {
            var files = first.files(MODEL);
            files.write(new WriteParam(BASE, "base"));
            files.write(new WriteParam(FILE, "one"));
            var stale = first.files(MODEL);
            stale.close();
            rejected("closed", () -> stale.listDetailed(DIRECTORY));
            assertEquals("one", files.read(FILE));
            Storage.install(new StorageRoots(roots.instance(), () -> roots.instance().gameDirectory().resolve("saves/two")));
            rejected("closed", () -> files.read(BASE));
            rejected("closed", () -> files.write(new WriteParam(LOCAL, "bad")));
            try (var second = WorkspaceSession.openCurrent(OPTIONS)) {
                var next = second.files(MODEL);
                assertEquals("base", next.read(FILE));
                next.write(new WriteParam(FILE, "two"));
                next.write(new WriteParam(BASE, "base2"));
            }
            Storage.install(roots);
            try (var reopened = WorkspaceSession.openCurrent(OPTIONS)) {
                assertEquals("one", reopened.files(MODEL).read(FILE));
                assertEquals("base2", reopened.files(MODEL).read(BASE));
            }
        } finally {
            Storage.clear();
        }
    }

    @Test public void worldOnlyHostDoesNotExposeOrCreateAnInstance() {
        try (var session = WorkspaceSession.openWorld(roots.world().agentWorkspaceDirectory(), OPTIONS)) {
            var files = session.files(MODEL);
            assertFalse(files.list("/").contains("/instance"));
            rejected("denied", () -> files.write(new WriteParam(BASE, "bad")));
            rejected("denied", () -> files.list("/instance"));
            files.appendText(new WriteParam(FILE, "local"));
            assertEquals("local", files.read(LOCAL));
            assertEquals(List.of(new FileEntry(FILE, WORLD)), files.listDetailed(DIRECTORY));
            files.delete(FILE);
            rejected("missing", () -> files.read(FILE));
            assertFalse(Files.exists(roots.instance().workspaceDirectory()));
        }
    }

    private static void rejected(String code, Runnable action) {
        var failure = assertThrows(WorkspaceException.class, action::run);
        assertEquals("workspace." + code, failure.getCode());
    }
}
