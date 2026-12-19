package mcbot.agent.integration.workspace;

import java.util.Map;
import mcbot.lua.contrib.LuaToolContributions;
import mcbot.lua.registry.LuaToolRegistry;
import mcbot.lua.runtime.RestrictedLuaRunner;
import mcbot.mcp.wire.ModJson;
import mcbot.workspace.access.WorkspaceCaller;
import mcbot.workspace.file.lua.WorkspaceFileLuaController;
import mcbot.workspace.file.mcp.WorkspaceFileMcpController;
import mcbot.workspace.session.WorkspaceSession;
import mcbot.workspace.shell.mcp.WorkspaceShellMcpController;

/** Explicit, world-local bindings. The server owns and closes the session, invalidating both sets of tools. */
public final class WorkspaceBindings {
    private final Map<Class<?>, Object> model;
    private final WorkspaceFileLuaController lua;

    public WorkspaceBindings(WorkspaceSession session) {
        model = Map.of(
                WorkspaceFileMcpController.class, new WorkspaceFileMcpController(session.files(WorkspaceCaller.MODEL)),
                WorkspaceShellMcpController.class, new WorkspaceShellMcpController(session.files(WorkspaceCaller.MODEL)));
        lua = new WorkspaceFileLuaController(session.files(WorkspaceCaller.LUA));
    }

    /** Only the in-process model registry receives these targets. */
    public Object modelTool(Class<?> type) {
        return model.get(type);
    }

    public LuaToolRegistry luaRegistry(ClassLoader loader) {
        return LuaToolContributions.load(loader).worldRegistry(
                type -> type == WorkspaceFileLuaController.class ? lua : null,
                (entry, args) -> entry.invoke(args, ModJson.toMap(args)), type -> null);
    }

    /** For a separately authorized queue. Public chat keeps its default host-free runner. */
    public <C> RestrictedLuaRunner<C> luaRunner(ClassLoader loader) {
        return new RestrictedLuaRunner<>(luaRegistry(loader), WorkspaceFileLuaController.class);
    }
}
