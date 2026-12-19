package mcbot.forge.console;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;

/**
 * Temporary {@link PlayerList} wrapper that records {@link #broadcastChatMessage} and
 * {@link #broadcastSystemMessage} output (e.g. {@code say}) while forwarding to the same player set.
 */
final class ForgeConsoleFeedbackPlayerList extends PlayerList {
    private final ForgeConsoleCommandFeedback feedback;

    ForgeConsoleFeedbackPlayerList(PlayerList delegate, ForgeConsoleCommandFeedback feedback) {
        super(
                delegate.getServer(),
                ForgePlayerListReflect.registries(delegate),
                ForgePlayerListReflect.playerIo(delegate),
                delegate.getMaxPlayers());
        this.feedback = feedback;
        ForgePlayerListFieldCopier.copyState(delegate, this);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION})
    @Override
    public void broadcastSystemMessage(@InfoParam(ParamTag.DETAIL) Component message, boolean overlay) {
        feedback.appendLine(message);
        super.broadcastSystemMessage(message, overlay);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION})
    @Override
    public void broadcastSystemMessage(
            @InfoParam(ParamTag.DETAIL)
            Component message, java.util.function.Function<ServerPlayer, Component> playerMessage, boolean overlay) {
        feedback.appendLine(message);
        super.broadcastSystemMessage(message, playerMessage, overlay);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION})
    @Override
    public void broadcastChatMessage(
            @InfoParam(ParamTag.DETAIL) PlayerChatMessage message, CommandSourceStack stack,
            @InfoParam(ParamTag.TYPE) ChatType.Bound boundType) {
        feedback.appendLine(boundType.decorate(message.decoratedContent()));
        super.broadcastChatMessage(message, stack, boundType);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION})
    @Override
    public void broadcastChatMessage(
            @InfoParam(ParamTag.DETAIL) PlayerChatMessage message,
            @InfoParam(ParamTag.SOURCE) ServerPlayer sender,
            @InfoParam(ParamTag.TYPE) ChatType.Bound boundType) {
        feedback.appendLine(boundType.decorate(message.decoratedContent()));
        super.broadcastChatMessage(message, sender, boundType);
    }
}