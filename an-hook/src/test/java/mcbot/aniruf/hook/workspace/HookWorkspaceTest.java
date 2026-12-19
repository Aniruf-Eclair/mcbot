package mcbot.aniruf.hook.workspace;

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
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.mount.domain.WorkspaceOptions;
import mcbot.workspace.session.WorkspaceSession;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class HookWorkspaceTest {
    private static final String RELATIVE = "hook/scripts/example.lua";
    private static final String SCRIPT = "/" + RELATIVE;

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void agentAndModelEditTheSameOverrideAndDeletionRestoresTheHookDefault() throws IOException {
        var roots = roots();
        try (var session = WorkspaceSession.open(roots, new WorkspaceOptions(Map.of(), HookWorkspace.mounts()))) {
            var hook = session.moduleFiles("hook");
            var agent = session.moduleFiles("agent");
            var model = session.files(MODEL);
            hook.write(new WriteParam("/instance" + SCRIPT, "default"));
            assertEquals(INSTANCE, agent.stat(SCRIPT).getSource());
            assertEquals("default", agent.read(SCRIPT));

            agent.write(new WriteParam(SCRIPT, "agent edit"));
            assertEquals(WORLD, hook.stat(SCRIPT).getSource());
            assertEquals("agent edit", model.read(SCRIPT));
            model.write(new WriteParam(SCRIPT, "model edit"));
            assertEquals("model edit", hook.read(SCRIPT));
            assertEquals("model edit", Files.readString(roots.world().agentWorkspaceDirectory().resolve(RELATIVE)));
            assertEquals("default", Files.readString(roots.instance().workspaceDirectory().resolve(RELATIVE)));

            agent.delete(SCRIPT);
            assertEquals(INSTANCE, hook.stat(SCRIPT).getSource());
            assertEquals("default", hook.read(SCRIPT));
        }
    }

    @Test
    public void luaIsReadOnlyAndItsGrantDoesNotExtendToOtherModuleIdentities() {
        try (var session = WorkspaceSession.open(roots(), new WorkspaceOptions(Map.of(), HookWorkspace.mounts()))) {
            var hook = session.moduleFiles("hook");
            var lua = session.files(LUA);
            var other = session.moduleFiles("lua");
            hook.write(new WriteParam("/instance" + SCRIPT, "default"));
            hook.write(new WriteParam(SCRIPT, "override"));
            assertFalse(other.list("/").contains("/hook"));
            for (String prefix : List.of("", "/world", "/instance")) {
                String path = prefix + SCRIPT;
                assertEquals(prefix.equals("/instance") ? "default" : "override", lua.read(path));
                denied(() -> lua.write(new WriteParam(path, "changed")));
                denied(() -> lua.delete(path));
                denied(() -> other.read(path));
                denied(() -> other.write(new WriteParam(path, "changed")));
            }
        }
    }

    private StorageRoots roots() {
        var game = folder.getRoot().toPath();
        return new StorageRoots(() -> game, () -> game.resolve("saves/test"));
    }

    private static void denied(Runnable action) {
        assertEquals("workspace.denied", assertThrows(WorkspaceException.class, action::run).getCode());
    }
}
