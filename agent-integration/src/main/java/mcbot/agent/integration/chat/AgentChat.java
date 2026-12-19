package mcbot.agent.integration.chat;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import mcbot.agent.context.domain.PublicChatSelfResult;
import mcbot.agent.integration.lua.QueuedPublicChatLua;
import mcbot.agent.integration.workspace.AgentWorkspace;
import mcbot.agent.runtime.AgentPublicChat;
import mcbot.agent.runtime.port.EnvironmentQueryChannel;
import mcbot.agent.runtime.port.PublicChatLua;
import mcbot.agent.ui.AgentContextHud;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.server.ServerChatOutput;
import mcbot.platform.api.server.event.PlayerJoined;
import mcbot.platform.api.server.event.PlayerLeft;
import mcbot.platform.api.server.event.PlayerPublicChat;
import mcbot.platform.api.server.event.ServerEvent;

/** The loader filters real players. This server-thread adapter tracks membership and samples their placement. */
public final class AgentChat implements AutoCloseable {
    private final AgentPublicChat chat;
    private final AgentPublicChatPlayerReader placement;
    private final AgentContextHud hud;
    private final ServerChatOutput output;
    @InfoParam({ParamTag.PARTICIPANT, ParamTag.IDENTITY})
    private final Set<UUID> players = new HashSet<>();

    public static AgentChat live(AgentWorkspace workspace, Executor serverThread, ServerChatOutput output,
                                 AnirufSession session, EntityRead entities, PlayerRead players) {
        return new AgentChat(workspace, serverThread, output, new AgentSelfReader(session, entities),
                players, new QueuedPublicChatLua());
    }

    /** For lifecycle-only platforms without a chat channel. */
    public static AgentChat silent(AgentWorkspace workspace) {
        return new AgentChat(workspace, null, null, null, null, null);
    }

    public AgentChat(AgentWorkspace workspace, Executor serverThread, ServerChatOutput output,
                     Supplier<PublicChatSelfResult> self, PlayerRead readers, PublicChatLua lua) {
        placement = readers == null ? null : new AgentPublicChatPlayerReader(readers);
        this.output = serverThread == null ? null : output;
        hud = this.output == null ? null
                : new AgentContextHud(serverThread, label -> players.forEach(id -> output.status(id, label)));
        try {
            chat = new AgentPublicChat(workspace.host(), serverThread, text -> output.companion(text),
                    text -> output.system(text), workspace::queryTools, lua, self, hud);
        } catch (RuntimeException | Error failure) {
            if (lua != null) lua.close();
            throw failure;
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.COMMUNICATION, MethodTag.EVENT})
    public void accept(@InfoParam(ParamTag.EVIDENCE) ServerEvent event) {
        if (event instanceof PlayerJoined joined) {
            var viewer = joined.player().uuid();
            if (!players.add(viewer)) return;
            if (players.size() == 1) chat.activate();
            if (hud != null && !hud.getLabel().isEmpty()) output.status(viewer, hud.getLabel());
        } else if (event instanceof PlayerLeft left) {
            if (players.remove(left.player().uuid()) && players.isEmpty()) {
                chat.silence();
                clearStatus();
            }
        } else if (event instanceof PlayerPublicChat message && output != null
                && players.contains(message.getPlayer().uuid())) {
            var player = message.getPlayer();
            chat.submit(message.getPlayerName(), message.getText(), player.uuid(),
                    placement == null ? null : placement.snapshot(player));
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.STATE})
    public boolean occupied() { return !players.isEmpty(); }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    public CompletionStage<Boolean> resetContext() {
        if (!occupied()) return CompletableFuture.completedFuture(false);
        var reset = chat.resetContext();
        clearStatus();
        return reset;
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    public void clearStatus() {
        if (hud != null) hud.clear();
    }

    public EnvironmentQueryChannel environmentChannel() {
        return chat.environmentChannel();
    }

    @Override
    public void close() {
        chat.close();
        clearStatus();
        players.clear();
    }
}
