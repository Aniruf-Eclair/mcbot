package mcbot.forge.console;

import java.util.function.Supplier;
import java.util.function.ToIntBiFunction;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.embodiment.ForgeAnirufEmbodiment;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.console.ConsoleCommandBatch;
import mcbot.platform.console.domain.ConsoleCommandParam;
import mcbot.platform.console.domain.ConsoleCommandResult;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;

/** The agent can only issue commands as the live companion bound to this world. */
@RequiredArgsConstructor
final class ForgeAnirufCommands {
    private final MinecraftServer server;
    private final ForgePlatformContext context;

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    ConsoleCommandResult run(@InfoParam(ParamTag.GOAL) ConsoleCommandParam param) {
        if (!server.isSameThread()) throw ForgeException.invalidState("Companion commands require the server thread");
        var bound = context.anirufSession().bound().orElse(null);
        if (bound == null || !context.isActiveFor(server)) return ConsoleCommandResult.fail("No bound companion");
        var player = server.getPlayerList().getPlayer(bound.uuid());
        return execute(param, () -> {
            // A preceding command may have changed the binding, player instance, level or position.
            if (!context.isActiveFor(server) || context.anirufSession().bound().orElse(null) != bound
                    || !ForgeAnirufEmbodiment.isCompanion(player) || !player.isAlive()
                    || server.getPlayerList().getPlayer(bound.uuid()) != player
                    || !bound.dimensionKey().equals(ForgeEntityRefs.dimensionKey(player.level()))
                    || player.serverLevel().getEntity(bound.uuid()) != player) return null;
            return player.createCommandSourceStack();
        }, server.getCommands()::performPrefixedCommand);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    static ConsoleCommandResult execute(
            @InfoParam(ParamTag.GOAL) ConsoleCommandParam param, Supplier<CommandSourceStack> boundSource,
                                        ToIntBiFunction<CommandSourceStack, String> dispatch) {
        return ConsoleCommandBatch.run(param, line -> {
            var source = boundSource.get();
            if (source == null) return ConsoleCommandResult.fail("No bound companion");
            var feedback = new ForgeConsoleCommandFeedback();
            // Keep the player's entity, position and level, even if the profile has elevated permissions.
            var ordinary = feedback.capture(source.withPermission(0));
            return feedback.result(dispatch.applyAsInt(ordinary, line));
        });
    }
}
