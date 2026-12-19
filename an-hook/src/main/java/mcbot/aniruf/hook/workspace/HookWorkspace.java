package mcbot.aniruf.hook.workspace;

import static mcbot.workspace.access.WorkspaceCaller.LUA;
import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static mcbot.workspace.access.WorkspaceCaller.module;
import static mcbot.workspace.enums.WorkspaceAccess.READ;
import static mcbot.workspace.enums.WorkspaceAccess.READ_WRITE;

import java.util.List;
import java.util.Map;
import mcbot.workspace.enums.WorkspaceScope;
import mcbot.workspace.mount.domain.MountSpec;

/** Hook script storage declarations for the shared workspace session. */
public final class HookWorkspace {
    private HookWorkspace() {}

    public static List<MountSpec> mounts() {
        return List.of(new MountSpec("/hook/scripts", WorkspaceScope.OVERLAY, "hook/scripts", "hook",
                Map.of(module("agent"), READ_WRITE, MODEL, READ_WRITE, LUA, READ)));
    }
}
