package mcbot.agent.integration.workspace;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import mcbot.agent.AgentHost;
import mcbot.agent.integration.behavior.GameplayCapabilityWiring;
import mcbot.agent.integration.lua.AgentLuaTools;
import mcbot.agent.integration.lua.QueuedPublicChatLua;
import mcbot.agent.integration.mcp.AgentToolExecutor;
import mcbot.agent.integration.mcp.AgentToolSource;
import mcbot.agent.integration.mcp.AgentVision;
import mcbot.agent.integration.mcp.IdleVision;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.agent.integration.memory.ObservationCues;
import mcbot.agent.runtime.domain.QueryTools;
import mcbot.agent.runtime.port.PublicChatLua;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.aniruf.experience.workspace.ExperienceWorkspace;
import mcbot.aniruf.hook.workspace.HookWorkspace;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.lua.contrib.LuaToolContributions;
import mcbot.lua.model.LuaModelQueue;
import mcbot.lua.registry.LuaToolRegistry;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.exception.McpException;
import mcbot.platform.storage.Storage;
import mcbot.workspace.mount.domain.WorkspaceOptions;
import mcbot.workspace.session.WorkspaceSession;

/** One save owns the mount table, the model dispatcher and any explicitly authorized script queue. */
public final class AgentWorkspace implements AutoCloseable {
    private final WorkspaceSession session;
    private final WorkspaceBindings bindings;
    private final AgentHost host;
    private final McpToolDispatcher dispatcher;
    private final AgentVision vision;
    private final IdleVision passiveSight;
    private final ObservationCues observations = new ObservationCues();
    private PublicChatLua authorizedScripts;
    private final LuaModelQueue programs = new LuaModelQueue();
    private LuaToolRegistry methods;

    public static AgentWorkspace openCurrent(AgentToolSource tools) {
        return openCurrent(tools, null);
    }

    public static AgentWorkspace openCurrent(AgentToolSource tools, AgentVision vision) {
        return openCurrent(tools, vision, null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static AgentWorkspace openCurrent(AgentToolSource tools, AgentVision vision,
            @InfoParam(ParamTag.EVIDENCE) IdleVision passiveSight) {
        Objects.requireNonNull(tools);
        return new AgentWorkspace(Storage.instance().jsonTableDirectory(), WorkspaceSession.openCurrent(options()), true,
                bindings -> tools.open(bindings::modelTool), vision, passiveSight);
    }

    /** Isolated embeddings without the loader's Storage binding. Takes ownership of the dispatcher. */
    public static AgentWorkspace openWorld(Path catalog, Path root, McpToolDispatcher tools) {
        return openWorld(catalog, root, tools, null);
    }

    public static AgentWorkspace openWorld(Path catalog, Path root, McpToolDispatcher tools, AgentVision vision) {
        return new AgentWorkspace(catalog, WorkspaceSession.openWorld(root, options()), false, ignored -> tools, vision,
                null);
    }

    private static WorkspaceOptions options() {
        var mounts = Stream.concat(HookWorkspace.mounts().stream(), ExperienceWorkspace.mounts().stream()).toList();
        return new WorkspaceOptions(Map.of(), mounts);
    }

    private AgentWorkspace(Path catalog, WorkspaceSession session, boolean withInstance,
                           Function<WorkspaceBindings, McpToolDispatcher> tools, AgentVision vision,
                           IdleVision passiveSight) {
        GameplayCapabilityWiring.install();
        this.vision = vision;
        this.passiveSight = passiveSight;
        this.session = session;
        try {
            if (withInstance) ExperienceWorkspace.initialize(session);
            bindings = new WorkspaceBindings(session);
            host = AgentHost.bind(catalog, session);
            dispatcher = tools.apply(bindings);
        } catch (RuntimeException | Error failure) {
            session.close();
            throw failure;
        }
    }

    public AgentHost host() { return host; }

    public synchronized QueryTools queryTools(ToolPolicyParam policy) {
        var bound = AgentToolExecutor.bind(dispatcher, policy, vision, observations, passiveSight);
        var selection = bound.getSelection();
        if (selection != null && !selection.getTools().isEmpty() && policy.isChat() && !policy.isDirect()) {
            if (methods == null) methods = LuaToolContributions.load(getClass().getClassLoader()).methodCatalog();
            var local = new AgentLuaTools(selection, methods, programs);
            if (!local.definitions().isEmpty()) bound.setLocalTools(local);
        }
        return bound;
    }

    /** Server-only caller policy. Public chat owns its separate, host-free queue. */
    public synchronized PublicChatLua authorizedLua(ToolPolicyParam policy) {
        var selection = queryTools(policy).getSelection();
        if (selection == null || selection.getTools().stream().noneMatch(t -> t.getContributionGroup() == Group.WORKSPACE)) {
            throw McpException.toolUnavailable();
        }
        if (authorizedScripts == null) {
            authorizedScripts = QueuedPublicChatLua.withWorkspace(
                    bindings.luaRunner(QueuedPublicChatLua.class.getClassLoader()));
        }
        return authorizedScripts;
    }

    @Override
    public synchronized void close() {
        programs.close();
        if (dispatcher != null) dispatcher.close();
        try {
            if (authorizedScripts != null) authorizedScripts.close();
        } finally {
            session.close();
        }
    }
}
