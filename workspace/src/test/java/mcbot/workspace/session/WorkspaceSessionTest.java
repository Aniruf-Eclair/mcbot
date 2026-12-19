package mcbot.workspace.session;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mcbot.workspace.access.WorkspaceCaller.LUA;
import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static mcbot.workspace.access.WorkspaceCaller.module;
import static mcbot.workspace.enums.WorkspaceAccess.READ;
import static mcbot.workspace.enums.WorkspaceAccess.READ_WRITE;
import static mcbot.workspace.enums.WorkspaceDirectory.CONTEXT;
import static mcbot.workspace.enums.WorkspaceDirectory.LUA_SCRIPTS;
import static mcbot.workspace.enums.WorkspaceDirectory.SHARED;
import static mcbot.workspace.enums.WorkspaceScope.WORLD;
import static mcbot.workspace.file.WorkspaceFiles.MAX_FILE_BYTES;
import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mcbot.platform.storage.Storage;
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.access.WorkspaceCaller;
import mcbot.workspace.enums.WorkspaceAccess;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.PrivateWorkspaceFiles;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.ReadRangeParam;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.mount.domain.MountSpec;
import mcbot.workspace.mount.domain.WorkspaceOptions;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class WorkspaceSessionTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static final String SCRIPT = "/lua/scripts/main.lua";
    private static final String MODULE = "/lua/modules/lib.lua";
    private static final String LOG = "/context/transcript.jsonl";
    private Path game;
    private Path workspace;
    private StorageRoots roots;

    @Before
    public void setup() throws IOException {
        game = folder.newFolder("game").toPath();
        roots = storage("first");
        workspace = roots.world().agentWorkspaceDirectory();
    }

    private StorageRoots storage(String world) {
        return new StorageRoots(() -> game, () -> game.resolve("saves").resolve(world));
    }

    @After
    public void clear() {
        Storage.clear();
    }

    @Test
    public void releasingHandlesDoesNotCloseOtherCallersOrTheSession() {
        try (var session = WorkspaceSession.open(roots)) {
            var retired = session.moduleFiles("agent");
            var model = session.files(MODEL);
            var anotherModel = session.files(MODEL);
            retired.append(new WriteParam(LOG, "ok"));
            model.write(new WriteParam(SCRIPT, "return 1"));
            retired.close();
            retired.close();
            model.close();
            rejected("closed", model::checkOpen);
            rejected("closed", () -> model.read(SCRIPT));
            rejected("closed", () -> retired.append(new WriteParam(LOG, "late")));
            rejected("closed", () -> retired.readRange(new ReadRangeParam(LOG, 0L, 2)));
            rejected("closed", () -> retired.archive(new RenameParam("/context", "/context-history/old")));
            assertEquals("ok", session.moduleFiles("agent").read(LOG));
            assertEquals("return 1", anotherModel.read(SCRIPT));
            assertEquals("return 1", session.files(LUA).read(SCRIPT));
        }
    }

    @Test
    public void editRenameAndDeleteHaveTheSameRulesOnDiskAndInMemory() throws IOException {
        try (var session = WorkspaceSession.open(roots)) {
            var files = session.files(MODEL);
            for (String mount : List.of("/sandbox", "/tmp")) {
                files.mkdir(mount + "/空 目录");
                assertTrue(files.stat(mount).isDirectory());
                String source = mount + "/空 目录/鱼.lua";
                String target = mount + "/a/b.lua";
                files.write(new WriteParam(mount + "//./空 目录/鱼.lua", "鱼"));
                assertEquals(Long.valueOf(3), files.stat(source).getSize());
                assertEquals(List.of(source), files.list(mount + "/空 目录"));
                assertFalse(files.stat(source).isDirectory());
                files.write(new WriteParam(source, "return 42"));
                files.rename(new RenameParam(source, target));
                assertEquals("return 42", files.read(target));
                assertEquals(List.of(), files.list(mount + "/空 目录"));
                assertEquals(List.of(mount + "/a", mount + "/空 目录"), files.list(mount));
                files.write(new WriteParam(source, "other"));
                rejected("exists", () -> files.rename(new RenameParam(source, target)));
                assertThrows(WorkspaceException.class, () -> files.delete(mount + "/空 目录"));
                assertThrows(WorkspaceException.class, () -> files.rename(new RenameParam(mount, source)));
                assertThrows(WorkspaceException.class, () -> files.write(new WriteParam(mount, "bad")));
                assertEquals("return 42", files.read(target));
                files.delete(target);
                rejected("missing", () -> files.read(target));
                rejected("limit", () -> files.write(new WriteParam(target, "大".repeat(MAX_FILE_BYTES / 3 + 1))));
            }
            assertFalse(Files.exists(workspace.resolve("tmp")));
            assertEquals("other", Files.readString(workspace.resolve("sandbox/空 目录/鱼.lua")));
        }
    }

    @Test
    public void modulesAndScriptsHaveDifferentAuthorityOverTheSameFile() throws IOException {
        try (var session = WorkspaceSession.open(roots)) {
            var model = session.files(MODEL);
            var runtime = session.files(LUA);
            var agent = session.moduleFiles("agent");
            var lua = session.moduleFiles("lua");
            assertEquals(List.of("/lua", "/sandbox", "/tmp"), model.list("/"));
            assertEquals(List.of("/lua/scripts"), model.list("/lua"));
            assertEquals(List.of("/lua/modules", "/lua/scripts"), runtime.list("/lua"));
            assertEquals(List.of("/tmp"), session.moduleFiles("unrelated").list("/"));
            model.write(new WriteParam(SCRIPT, "return 1"));
            assertEquals("return 1", runtime.read(SCRIPT));
            lua.write(new WriteParam(SCRIPT, "return 2"));
            assertEquals("return 2", agent.read(SCRIPT));
            agent.write(new WriteParam(SCRIPT, "return 3"));
            assertEquals("return 3", Files.readString(workspace.resolve("lua/scripts/main.lua")));
            assertEquals("return 3", model.read(SCRIPT));
            lua.write(new WriteParam(MODULE, "return 'lib'"));
            assertEquals("return 'lib'", runtime.read(MODULE));
            rejected("denied", () -> runtime.write(new WriteParam(SCRIPT, "bad")));
            rejected("denied", () -> runtime.mkdir("/lua/scripts/new"));
            rejected("denied", () -> runtime.delete(SCRIPT));
            rejected("denied", () -> runtime.rename(new RenameParam(SCRIPT, "/tmp/new")));
            rejected("denied", () -> model.read(MODULE));
            rejected("denied", () -> model.read("/shared/file"));
            rejected("denied", () -> agent.append(new WriteParam(SCRIPT, "not private")));
            assertFalse(model instanceof PrivateWorkspaceFiles);
            assertFalse(runtime instanceof PrivateWorkspaceFiles);
            rejected("denied", () -> model.rename(new RenameParam(SCRIPT, "/sandbox/foo")));
            rejected("denied", () -> model.rename(new RenameParam(SCRIPT, LOG)));
            rejected("denied", () -> model.rename(new RenameParam(LOG, SCRIPT)));
        }
    }

    @Test
    public void explicitServerGrantsAreSnapshottedAndCannotPublishPrivateContext() {
        var grants = new HashMap<WorkspaceCaller, WorkspaceAccess>();
        grants.put(MODEL, READ);
        var additional = new MountSpec("/notes", WORLD, "notes", "notes", grants);
        var options = new WorkspaceOptions(Map.of(LUA_SCRIPTS, Map.of(LUA, READ_WRITE),
                SHARED, Map.of(module("notes"), READ_WRITE, MODEL, READ, LUA, READ)), List.of(additional));
        try (var session = WorkspaceSession.open(roots, options)) {
            var model = session.files(MODEL);
            var runtime = session.files(LUA);
            var notes = session.moduleFiles("notes");
            grants.put(MODEL, READ_WRITE);
            runtime.write(new WriteParam(SCRIPT, "return 4"));
            assertEquals("return 4", model.read(SCRIPT));
            notes.write(new WriteParam("/notes/a", "private writer"));
            assertEquals("private writer", model.read("/notes/a"));
            rejected("denied", () -> model.write(new WriteParam("/notes/a", "bad")));
            rejected("denied", () -> runtime.list("/notes"));
            notes.write(new WriteParam("/shared/note", "shared"));
            assertEquals("shared", model.read("/shared/note"));
            assertEquals("shared", runtime.read("/shared/note"));
            rejected("denied", () -> model.delete("/shared/note"));
        }
        rejected("denied", () -> WorkspaceSession.open(roots,
                new WorkspaceOptions(Map.of(CONTEXT, Map.of(MODEL, READ)), List.of())));
    }

    @Test
    public void oldHandlesCannotSurviveStorageChangesEvenWithTheSameReinstalledRoots() {
        Storage.install(roots);
        try (var session = WorkspaceSession.openCurrent()) {
            var files = session.files(MODEL);
            var internal = session.moduleFiles("agent");
            files.write(new WriteParam(SCRIPT, "first"));
            files.write(new WriteParam("/tmp/a", "volatile"));
            session.moduleFiles("lua").write(new WriteParam(MODULE, "shared library"));
            Storage.install(storage("second"));
            rejected("closed", () -> files.read(SCRIPT));
            rejected("closed", () -> files.read("/tmp/a"));
            rejected("closed", () -> internal.append(new WriteParam(LOG, "bad")));
            rejected("closed", () -> session.files(MODEL));
            try (var next = WorkspaceSession.openCurrent()) {
                rejected("missing", () -> next.files(MODEL).read(SCRIPT));
                assertEquals("shared library", next.files(LUA).read(MODULE));
                next.files(MODEL).write(new WriteParam(SCRIPT, "second"));
            }
            Storage.install(roots);
            rejected("closed", files::checkOpen);
            try (var reopened = WorkspaceSession.openCurrent()) {
                assertEquals("first", reopened.files(MODEL).read(SCRIPT));
                assertEquals(List.of(), reopened.files(MODEL).list("/tmp"));
                Storage.clear();
                rejected("closed", () -> reopened.files(LUA));
            }
        }
    }

    @Test
    public void temporaryIsPrivateToEachServerPrincipalAndClosedHandlesFailAcrossAllOperations() {
        WorkspaceFiles stale;
        try (var session = WorkspaceSession.open(roots)) {
            stale = session.files(MODEL);
            for (var identity : List.of(MODEL, LUA, module("agent"), module("lua"), module("model"))) {
                var files = session.files(identity);
                assertEquals(List.of(), files.list("/tmp"));
                files.write(new WriteParam("/tmp/tag", "mine"));
                assertEquals("mine", session.files(identity).read("/tmp/tag"));
            }
            stale.write(new WriteParam(SCRIPT, "persist"));
        }
        rejected("closed", () -> stale.list("/"));
        rejected("closed", () -> stale.stat(SCRIPT));
        rejected("closed", () -> stale.read("/tmp/tag"));
        rejected("closed", () -> stale.write(new WriteParam(SCRIPT, "overwrite")));
        rejected("closed", () -> stale.mkdir("/sandbox/more"));
        rejected("closed", () -> stale.rename(new RenameParam(SCRIPT, "/lua/scripts/new")));
        rejected("closed", () -> stale.delete(SCRIPT));
        try (var reopened = WorkspaceSession.open(roots)) {
            assertEquals("persist", reopened.files(MODEL).read(SCRIPT));
            assertEquals(List.of(), reopened.files(MODEL).list("/tmp"));
        }
    }

    @Test
    public void legacyWorldLayoutAllowsPrivateAppendReadAndWholeContextRotation() throws IOException {
        Files.createDirectories(workspace.resolve("context"));
        Files.writeString(workspace.resolve("context/transcript.jsonl"), "old\n");
        Files.createDirectories(workspace.resolve("sandbox"));
        Files.writeString(workspace.resolve("sandbox/kept"), "legacy");
        try (var session = WorkspaceSession.openWorld(workspace)) {
            var agent = session.moduleFiles("agent");
            var model = session.files(MODEL);
            assertEquals("legacy", model.read("/sandbox/kept"));
            assertEquals("old\n", agent.read(LOG));
            agent.append(new WriteParam(LOG, "a".repeat(MAX_FILE_BYTES)));
            agent.append(new WriteParam(LOG, "尾"));
            assertArrayEquals("a尾".getBytes(UTF_8), agent.readRange(new ReadRangeParam(LOG, 3L + MAX_FILE_BYTES, 20)));
            assertEquals(Long.valueOf(MAX_FILE_BYTES + 7L), agent.stat(LOG).getSize());
            rejected("limit", () -> agent.read(LOG));
            rejected("denied", () -> model.read(LOG));
            rejected("denied", () -> model.list("/context"));
            rejected("denied", () -> session.files(LUA).list("/context-history"));
            rejected("denied", () -> session.files(module("other")).read(LOG));
            agent.write(new WriteParam("/context/archive/page", "page"));
            agent.archive(new RenameParam("/context", "/context-history/first"));
            assertFalse(Files.exists(workspace.resolve("context")));
            assertEquals("page", Files.readString(workspace.resolve("context-history/first/archive/page")));
            rejected("denied", () -> model.read("/context-history/first/archive/page"));
            agent.append(new WriteParam(LOG, "new"));
            rejected("exists", () -> agent.archive(new RenameParam("/context", "/context-history/first")));
            assertEquals("new", agent.read(LOG));
        }
    }

    private static void rejected(String code, Runnable action) {
        var failure = assertThrows(WorkspaceException.class, action::run);
        assertEquals("workspace." + code, failure.getCode());
    }
}
