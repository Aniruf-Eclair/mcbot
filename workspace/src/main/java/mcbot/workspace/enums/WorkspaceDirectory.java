package mcbot.workspace.enums;

import static mcbot.workspace.access.WorkspaceCaller.LUA;
import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static mcbot.workspace.access.WorkspaceCaller.module;
import static mcbot.workspace.enums.WorkspaceAccess.READ;
import static mcbot.workspace.enums.WorkspaceAccess.READ_WRITE;
import static mcbot.workspace.enums.WorkspaceScope.INSTANCE;
import static mcbot.workspace.enums.WorkspaceScope.MEMORY;
import static mcbot.workspace.enums.WorkspaceScope.WORLD;

import java.util.Map;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import mcbot.workspace.access.WorkspaceCaller;

/** Server defaults. Ownership does not implicitly grant access to the model or a Lua program. */
@Getter
@RequiredArgsConstructor
public enum WorkspaceDirectory {
    CONTEXT("/context", WORLD, "context", "agent", Map.of()),
    CONTEXT_HISTORY("/context-history", WORLD, "context-history", "agent", Map.of()),
    SANDBOX("/sandbox", WORLD, "sandbox", "agent", Map.of(MODEL, READ_WRITE)),
    LUA_SCRIPTS("/lua/scripts", WORLD, "lua/scripts", "lua",
            Map.of(module("agent"), READ_WRITE, MODEL, READ_WRITE, LUA, READ)),
    LUA_MODULES("/lua/modules", INSTANCE, "lua/modules", "lua", Map.of(LUA, READ)),
    SHARED("/shared", WORLD, "shared", "shared", Map.of()),
    TEMP("/tmp", MEMORY, "tmp", "workspace", Map.of());

    private final String path;
    private final WorkspaceScope scope;
    private final String directory;
    private final String owner;
    private final Map<WorkspaceCaller, WorkspaceAccess> grants;
}
