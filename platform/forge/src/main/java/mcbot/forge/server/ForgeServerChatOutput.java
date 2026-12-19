package mcbot.forge.server;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.log.broadcast.PublicLogSettings;
import mcbot.platform.api.server.ServerChatOutput;
import mcbot.platform.console.Console;
import mcbot.platform.console.domain.ConsoleMessageParam;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.MinecraftServer;

/** Outbound only. The server never processes a companion reply as a command or a client chat packet. */
@RequiredArgsConstructor
public final class ForgeServerChatOutput implements ServerChatOutput {
    private final MinecraftServer server;
    private final ForgePlatformContext context;

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION})
    @Override
    public void companion(@InfoParam(ParamTag.DETAIL) String text) {
        if (!active()) return;
        var body = context.anirufSession().bound()
                .flatMap(ref -> ForgeEntityRefs.resolvePlayer(server, ref.entity()))
                .orElse(null);
        var players = server.getPlayerList();
        if (body == null || body.isRemoved() || players.getPlayer(body.getUUID()) != body) {
            broadcast(text, false);
            return;
        }
        // Player#getDisplayName uses the profile and team formatting even after a custom name is set.
        Component name = speakerName(body.getCustomName(), body.getDisplayName());
        var type = ChatType.bind(ChatType.CHAT, body.level().registryAccess(), name);
        boolean unsignedAllowed = !server.enforceSecureProfile() && body.getChatSession() == null;
        players.broadcastChatMessage(message(body.getUUID(), text, unsignedAllowed), body, type);
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    static Component speakerName(Component custom, Component display) {
        return custom == null || custom.getString().isBlank() ? display : custom;
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    static PlayerChatMessage message(@InfoParam(ParamTag.SOURCE) UUID sender,
            @InfoParam(ParamTag.DETAIL) String text, boolean unsignedAllowed) {
        // Secure clients reject unsigned player packets. The vanilla Disguised route can still
        // use ChatType.CHAT, including for text beyond the player packet's UTF-16 limit.
        return unsignedAllowed && text.length() <= SharedConstants.MAX_CHAT_LENGTH
                ? PlayerChatMessage.unsigned(sender, text) : PlayerChatMessage.system(text);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION})
    @Override
    public void system(@InfoParam(ParamTag.DETAIL) String text) {
        if (active()) broadcast(text, true);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION})
    @Override
    public void status(@InfoParam(ParamTag.TARGET) UUID viewer, @InfoParam(ParamTag.DETAIL) String text) {
        if (!active()) return;
        var player = server.getPlayerList().getPlayer(viewer);
        if (player != null) ForgeChatStatusNetwork.send(player.connection.connection, text);
    }

    /** Unbound speech uses the same delivery mechanism as a notice but is always public. */
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.INTENTION})
    static void broadcast(@InfoParam(ParamTag.DETAIL) String text, boolean agentNotice) {
        if (!agentNotice || PublicLogSettings.snapshot().isAgentErrors()) Console.log(new ConsoleMessageParam(text));
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    private boolean active() {
        return ForgePlatformContext.getOrNull() == context && server.isRunning();
    }
}
