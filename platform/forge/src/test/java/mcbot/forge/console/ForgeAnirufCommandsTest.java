package mcbot.forge.console;

import com.mojang.brigadier.CommandDispatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.platform.console.domain.ConsoleCommandParam;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.ListPlayersCommand;
import net.minecraft.server.commands.TeleportCommand;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.*;

public class ForgeAnirufCommandsTest {
    private static CommandSourceStack elevated() {
        return new CommandSourceStack(CommandSource.NULL, new Vec3(5, 64, -3), Vec2.ZERO, null,
                4, "Aniruf", Component.literal("Aniruf"), null, null);
    }

    @Test public void vanillaPermissionChecksApplyToEveryLineEvenForElevatedProfiles() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        ListPlayersCommand.register(dispatcher);
        TeleportCommand.register(dispatcher);
        var original = elevated();
        var processed = new ArrayList<String>();
        var param = new ConsoleCommandParam("list\n/tp @s 1 2 3\n teleport @s 4 5 6");
        var result = ForgeAnirufCommands.execute(param, () -> original, (source, line) -> {
            assertTrue(source.hasPermission(0));
            assertFalse(source.hasPermission(1));
            assertEquals(original.getTextName(), source.getTextName());
            assertEquals(original.getPosition(), source.getPosition());
            String name = line.replaceFirst("^/", "").split(" ")[0];
            processed.add(name);
            var command = dispatcher.getRoot().getChild(name);
            assertTrue(command.canUse(original));
            if (command.canUse(source)) {
                source.sendSuccess(() -> Component.literal("ok " + name), false);
                return 1;
            }
            source.sendFailure(Component.literal("denied " + name));
            return 0;
        });
        assertEquals(List.of("list", "tp", "teleport"), processed);
        assertFalse(result.isSuccess());
        assertEquals(List.of("ok list", "denied tp", "denied teleport"), result.getLines());
        assertTrue(original.hasPermission(4));
    }

    @Test public void missingOrLostBindingCannotFallBackToConsole() {
        var live = new AtomicReference<>(elevated());
        var result = ForgeAnirufCommands.execute(new ConsoleCommandParam("list\nlist"), live::get, (source, line) -> {
            assertNotNull(live.getAndSet(null));
            source.sendSuccess(() -> Component.literal("first"), false);
            return 1;
        });
        assertFalse(result.isSuccess());
        assertEquals(List.of("first", "No bound companion"), result.getLines());
        assertFalse(ForgeAnirufCommands.execute(new ConsoleCommandParam("list"), live::get,
                (source, line) -> { throw new AssertionError(); }).isSuccess());
    }
}
