package mcbot.aniruf.experience.workspace;

import static mcbot.workspace.access.WorkspaceCaller.LUA;
import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static mcbot.workspace.enums.WorkspaceScope.INSTANCE;
import static mcbot.workspace.enums.WorkspaceScope.WORLD;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import mcbot.aniruf.experience.catalog.ExperienceCatalog;
import mcbot.aniruf.experience.catalog.domain.TopicParam;
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.mount.domain.WorkspaceOptions;
import mcbot.workspace.session.WorkspaceSession;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ExperienceWorkspaceTest {
    private static final String SCRIPT = "/experience/scripts/example.lua";
    private static final String NOTE = "/experience/notes/edge_movement.md";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void defaultsComeFromTheCatalogAndOnlyPopulateInstanceNotes() throws IOException {
        var roots = roots("first");
        var catalog = ExperienceCatalog.load(getClass().getClassLoader());
        String expected = catalog.read(new TopicParam("edge_movement")).getText();
        try (var session = open(roots)) {
            ExperienceWorkspace.initialize(session);
            var model = session.files(MODEL);
            assertEquals(List.of(NOTE), model.list("/experience/notes"));
            assertEquals(INSTANCE, model.stat(NOTE).getSource());
            assertEquals(expected, model.read(NOTE));
            assertEquals(expected, Files.readString(roots.instance().workspaceDirectory().resolve(NOTE.substring(1))));
            assertFalse(Files.exists(roots.instance().workspaceDirectory().resolve("experience/scripts")));
            assertFalse(Files.exists(roots.world().agentWorkspaceDirectory().resolve("experience")));
        }
    }

    @Test
    public void existingWorldNotesDoNotBlockSeedingAndInstanceEditsSurviveReopening() {
        var roots = roots("first");
        try (var session = open(roots)) {
            var agent = session.moduleFiles("agent");
            agent.write(new WriteParam(NOTE, "world edit"));
            ExperienceWorkspace.initialize(session);
            assertEquals("world edit", agent.read(NOTE));
            assertFalse(agent.read("/instance" + NOTE).isEmpty());
            agent.write(new WriteParam("/instance" + NOTE, "agent edit"));
        }
        try (var session = open(roots("second"))) {
            ExperienceWorkspace.initialize(session);
            var model = session.files(MODEL);
            assertEquals("agent edit", model.read(NOTE));
            model.write(new WriteParam("/instance" + NOTE, ""));
        }
        try (var session = open(roots)) {
            ExperienceWorkspace.initialize(session);
            var owner = session.moduleFiles("experience");
            assertEquals("world edit", owner.read(NOTE));
            assertEquals("", owner.read("/instance" + NOTE));
        }
    }

    @Test
    public void ownerAgentAndModelShareWorldEditsAndFallBackToTheInstanceInBothMounts() throws IOException {
        var roots = roots("first");
        try (var session = open(roots)) {
            var owner = session.moduleFiles("experience");
            var agent = session.moduleFiles("agent");
            var model = session.files(MODEL);
            for (String path : List.of(SCRIPT, NOTE)) {
                owner.write(new WriteParam("/instance" + path, "base"));
                assertEquals("base", agent.read(path));
                agent.write(new WriteParam(path, "agent edit"));
                assertEquals(WORLD, owner.stat(path).getSource());
                assertEquals("agent edit", model.read(path));
                model.write(new WriteParam(path, "model edit"));
                assertEquals("model edit", owner.read(path));
                assertEquals("model edit", Files.readString(
                        roots.world().agentWorkspaceDirectory().resolve(path.substring(1))));
                assertEquals("base", Files.readString(roots.instance().workspaceDirectory().resolve(path.substring(1))));
            }
        }
        try (var session = open(roots("second"))) {
            for (String path : List.of(SCRIPT, NOTE)) assertEquals("base", session.files(MODEL).read(path));
        }
        try (var session = open(roots)) {
            var owner = session.moduleFiles("experience");
            for (String path : List.of(SCRIPT, NOTE)) {
                assertEquals("model edit", owner.read(path));
                owner.delete(path);
                assertEquals(INSTANCE, owner.stat(path).getSource());
                assertEquals("base", owner.read(path));
            }
        }
    }

    @Test
    public void luaCanOnlyReadScriptsAndUnrelatedModulesCannotDiscoverEitherMount() {
        try (var session = open(roots("first"))) {
            var owner = session.moduleFiles("experience");
            var lua = session.files(LUA);
            var other = session.moduleFiles("lua");
            for (String path : List.of(SCRIPT, NOTE)) {
                owner.write(new WriteParam("/instance" + path, "base"));
                owner.write(new WriteParam(path, "edit"));
            }
            for (String prefix : List.of("", "/world", "/instance")) {
                assertEquals(List.of(prefix + "/experience/scripts"), lua.list(prefix + "/experience"));
                assertEquals(prefix.equals("/instance") ? "base" : "edit", lua.read(prefix + SCRIPT));
                denied(() -> lua.read(prefix + NOTE));
                denied(() -> other.list(prefix + "/experience"));
                for (String path : List.of(prefix + SCRIPT, prefix + NOTE)) {
                    denied(() -> lua.write(new WriteParam(path, "new")));
                    denied(() -> lua.delete(path));
                    denied(() -> other.read(path));
                    denied(() -> other.write(new WriteParam(path, "new")));
                }
            }
        }
    }

    @Test
    public void forbiddenInstanceEntriesAreNotTreatedAsMissing() throws IOException {
        var roots = roots("first");
        try (var session = open(roots)) {
            var target = folder.newFile("original").toPath();
            var note = roots.instance().workspaceDirectory().resolve(NOTE.substring(1));
            Files.createDirectories(note.getParent());
            Files.createSymbolicLink(note, target);
            denied(() -> ExperienceWorkspace.initialize(session));
            assertEquals(target, Files.readSymbolicLink(note));
            assertEquals("", Files.readString(target));
            assertFalse(Files.exists(roots.world().agentWorkspaceDirectory().resolve("experience")));
        }
    }

    private StorageRoots roots(String world) {
        var game = folder.getRoot().toPath();
        return new StorageRoots(() -> game, () -> game.resolve("saves").resolve(world));
    }

    private static WorkspaceSession open(StorageRoots roots) {
        return WorkspaceSession.open(roots, new WorkspaceOptions(Map.of(), ExperienceWorkspace.mounts()));
    }

    private static void denied(Runnable action) {
        assertEquals("workspace.denied", assertThrows(WorkspaceException.class, action::run).getCode());
    }
}
