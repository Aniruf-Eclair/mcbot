package mcbot.forge.console;

import com.mojang.brigadier.ResultConsumer;
import java.util.ArrayList;
import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.console.domain.ConsoleCommandResult;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

/**
 * Collects command feedback for one {@link mcbot.platform.console.ConsoleCommands#run} invocation.
 *
 * <p>Paths (MC 1.20.1): {@link CommandSourceStack#sendSuccess}/{@link CommandSourceStack#sendFailure} and
 * stack {@link CommandSourceStack#sendSystemMessage}/{@link CommandSourceStack#sendChatMessage} without entity
 * route to {@link CommandSource#sendSystemMessage}; {@link ForgeConsoleFeedbackPlayerList} captures
 * {@code say}/system broadcast via {@link net.minecraft.server.players.PlayerList#broadcastChatMessage} and
 * {@link net.minecraft.server.players.PlayerList#broadcastSystemMessage}. Brigadier {@link ResultConsumer} and
 * {@code Commands#performPrefixedCommand} return code jointly determine success.
 */
final class ForgeConsoleCommandFeedback {
    private final List<String> lines = new ArrayList<>();
    private boolean brigadierSucceeded = true;

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    List<String> lines() {
        return lines;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.OBSERVATION})
    CommandSourceStack capture(CommandSourceStack stack) {
        return stack.withSource(source()).withCallback(brigadierConsumer());
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.OUTCOME})
    ConsoleCommandResult result(int returnCode) {
        boolean success = commandSucceeded(returnCode);
        if (!success && lines.isEmpty()) return ConsoleCommandResult.fail("Command failed with no feedback");
        return ConsoleCommandResult.ok(lines, success);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    CommandSource source() {
        return new CommandSource() {
            @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION})
            @Override
            public void sendSystemMessage(@InfoParam(ParamTag.DETAIL) Component message) {
                appendLine(message);
            }

            @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
            @Override
            public boolean shouldInformAdmins() {
                return false;
            }

            @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
            @Override
            public boolean alwaysAccepts() {
                return true;
            }
        };
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    ResultConsumer<CommandSourceStack> brigadierConsumer() {
        return (context, success, result) -> brigadierSucceeded = success;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    boolean brigadierSucceeded() {
        return brigadierSucceeded;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    boolean commandSucceeded(int returnCode) {
        return returnCode > 0 && brigadierSucceeded;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    void appendLine(@InfoParam(ParamTag.DETAIL) Component message) {
        if (message == null) {
            return;
        }
        String text = message.getString();
        if (!text.isEmpty()) {
            lines.add(text);
        }
    }
}
