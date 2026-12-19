package mcbot.forge.console;

import java.util.List;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.console.ConsoleCommandBatch;
import mcbot.platform.console.ConsoleCommands;
import mcbot.platform.console.constant.ConsoleBroadcastFormat;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.console.domain.ConsoleMessageParam;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Executes commands on the dedicated/integrated server thread with op-level permissions. */
public final class ForgeConsoleCommands implements ConsoleCommands {
    private static final Logger LOG = LoggerFactory.getLogger(ForgeConsoleCommands.class);

    private final Supplier<MinecraftServer> server;

    public ForgeConsoleCommands(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public ConsoleCommandResult run(@InfoParam(ParamTag.GOAL) ConsoleCommandParam param) {
        assertServerThread();
        return ConsoleCommandBatch.run(param, this::executeSingleLine);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public ConsoleCommandResult log(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param) {
        String body = requireMessage(param);
        return broadcastMessage(
                param,
                Component.literal(body).withStyle(ChatFormatting.WHITE),
                ConsoleBroadcastFormat.formattedLog(body));
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public ConsoleCommandResult warn(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param) {
        String body = requireMessage(param);
        return broadcastMessage(
                param,
                Component.literal(ConsoleBroadcastFormat.WARN_LABEL)
                        .withStyle(ChatFormatting.YELLOW) // {@link ConsoleBroadcastFormat#WARN_LABEL_RGB}
                        .append(Component.literal(body)
                                .withStyle(Style.EMPTY.withColor(
                                        TextColor.fromRgb(ConsoleBroadcastFormat.WARN_BODY_RGB)))),
                ConsoleBroadcastFormat.formattedWarn(body));
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public ConsoleCommandResult error(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param) {
        String body = requireMessage(param);
        return broadcastMessage(
                param,
                Component.literal(ConsoleBroadcastFormat.ERROR_LABEL)
                        .withStyle(ChatFormatting.RED) // {@link ConsoleBroadcastFormat#ERROR_LABEL_RGB}
                        .append(Component.literal(body)
                                .withStyle(Style.EMPTY.withColor(
                                        TextColor.fromRgb(ConsoleBroadcastFormat.ERROR_BODY_RGB)))),
                ConsoleBroadcastFormat.formattedError(body));
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.INTENTION, MethodTag.OUTCOME})
    private ConsoleCommandResult broadcastMessage(
            @InfoParam(ParamTag.GOAL) ConsoleMessageParam param, Component component, String formattedLine) {
        assertServerThread();
        String text = requireMessage(param);
        try {
            server.get().getPlayerList().broadcastSystemMessage(component, false);
            return ConsoleCommandResult.ok(List.of(formattedLine), true);
        } catch (Exception e) {
            LOG.warn("Console broadcast failed: {}", text, e);
            return ConsoleCommandResult.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static String requireMessage(@InfoParam(ParamTag.GOAL) ConsoleMessageParam param) {
        String message = param.getMessage();
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Message must not be empty");
        }
        return message.strip();
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    private ConsoleCommandResult executeSingleLine(String strippedLine) {
        String command = strippedLine;
        if (command.startsWith("/")) {
            command = command.substring(1);
        }
        MinecraftServer minecraftServer = server.get();
        ForgeConsoleCommandFeedback feedback = new ForgeConsoleCommandFeedback();
        var source = feedback.capture(minecraftServer.createCommandSourceStack().withPermission(4));
        try (ForgeConsoleCommandPlayerListScope ignored = new ForgeConsoleCommandPlayerListScope(minecraftServer, feedback)) {
            return feedback.result(minecraftServer.getCommands().performPrefixedCommand(source, command));
        } catch (Exception e) {
            LOG.warn("Console command failed: {}", command, e);
            return ConsoleCommandResult.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void assertServerThread() {
        if (!server.get().isSameThread()) {
            throw new IllegalStateException("ConsoleCommands must run on the server thread");
        }
    }
}
