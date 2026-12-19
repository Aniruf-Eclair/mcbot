package mcbot.agent.integration.lifecycle;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;
import mcbot.agent.integration.behavior.GameplayCapabilityWiring;
import mcbot.agent.integration.chat.AgentChat;
import mcbot.agent.integration.mcp.AgentToolSource;
import mcbot.agent.integration.mcp.AgentVision;
import mcbot.agent.integration.mcp.IdleVision;
import mcbot.agent.integration.workspace.AgentWorkspace;
import mcbot.agent.runtime.port.EnvironmentQueryChannel;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.server.ServerChatOutput;
import mcbot.platform.api.server.ServerEventListener;
import mcbot.platform.api.server.ServerEvents;
import mcbot.platform.api.server.event.ServerEvent;
import mcbot.platform.api.server.event.ServerStopping;

/** Owned by the loader. A retained listener or control panel can only act on its original world. */
public final class AgentServerBootstrap implements AutoCloseable {
    private World current;

    /** Called after the loader has installed this world's storage roots and native ports. */
    public void installCurrent(ServerEvents events, Executor serverThread, ServerChatOutput output,
                               AgentToolSource tools, AnirufSession session, EntityRead entities, PlayerRead players) {
        installCurrent(events, serverThread, output, tools, session, entities, players, null, null);
    }

    public void installCurrent(ServerEvents events, Executor serverThread, ServerChatOutput output,
                               AgentToolSource tools, AnirufSession session, EntityRead entities, PlayerRead players,
                               AgentVision vision) {
        installCurrent(events, serverThread, output, tools, session, entities, players, vision, null);
    }

    /** Screenshot vision may be absent. Passive facts still use the loader's IdleVision. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public synchronized AgentWorkspace installCurrent(ServerEvents events, Executor serverThread, ServerChatOutput output,
                               AgentToolSource tools, AnirufSession session, EntityRead entities, PlayerRead players,
                               AgentVision vision, @InfoParam(ParamTag.EVIDENCE) IdleVision passiveSight) {
        install(events, () -> AgentWorkspace.openCurrent(tools, vision, passiveSight),
                workspace -> AgentChat.live(workspace, serverThread, output, session, entities, players));
        return current == null ? null : current.workspace;
    }

    /** Server thread only. Lazy factories keep duplicate notifications from opening extra mounts or queues. */
    public synchronized void install(ServerEvents events, Supplier<AgentWorkspace> open,
                                     Function<AgentWorkspace, AgentChat> connect) {
        GameplayCapabilityWiring.install();
        Objects.requireNonNull(events);
        if (current != null && current.events == events) return;
        close();
        var workspace = open.get();
        try {
            current = new World(events, workspace, Objects.requireNonNull(connect.apply(workspace)));
            events.add(current);
        } catch (RuntimeException | Error failure) {
            if (current == null) workspace.close();
            else close();
            throw failure;
        }
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    public synchronized boolean isActive() {
        return current != null && current.chat.occupied() && current.workspace.host().isActive();
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    public synchronized CompletionStage<Boolean> resetContext(ServerEvents events) {
        if (current == null || current.events != events) return CompletableFuture.completedFuture(false);
        return current.chat.resetContext();
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    public synchronized void modelChanged(ServerEvents events) {
        if (current != null && current.events == events) current.chat.clearStatus();
    }

    public synchronized EnvironmentQueryChannel environmentChannel() {
        return current == null ? null : current.chat.environmentChannel();
    }

    @Override
    public synchronized void close() {
        var world = current;
        if (world == null) return;
        current = null;
        try (var workspace = world.workspace; var chat = world.chat) {
            world.events.remove(world);
        }
    }

    private final class World implements ServerEventListener {
        private final ServerEvents events;
        private final AgentWorkspace workspace;
        private final AgentChat chat;

        World(ServerEvents events, AgentWorkspace workspace, AgentChat chat) {
            this.events = events;
            this.workspace = workspace;
            this.chat = chat;
        }

        @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
        @Override
        public void onServerEvent(@InfoParam(ParamTag.EVIDENCE) ServerEvent event) {
            synchronized (AgentServerBootstrap.this) {
                if (current != this) return;
                if (event instanceof ServerStopping) close();
                else chat.accept(event);
            }
        }
    }
}
