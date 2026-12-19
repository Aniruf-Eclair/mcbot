package mcbot.forge.console;

import java.lang.reflect.Field;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.PlayerList;

/** Swaps {@link MinecraftServer}'s {@link PlayerList} for broadcast capture for the duration of one command. */
final class ForgeConsoleCommandPlayerListScope implements AutoCloseable {
    private final MinecraftServer server;
    private final PlayerList previous;

    ForgeConsoleCommandPlayerListScope(MinecraftServer server, ForgeConsoleCommandFeedback feedback) {
        this.server = server;
        PlayerList original = server.getPlayerList();
        PlayerList capturing = new ForgeConsoleFeedbackPlayerList(original, feedback);
        this.previous = swap(server, capturing);
    }

    @Override
    public void close() {
        swap(server, previous);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static PlayerList swap(MinecraftServer server, PlayerList list) {
        try {
            Field field = MinecraftServer.class.getDeclaredField("playerList");
            field.setAccessible(true);
            PlayerList previous = (PlayerList) field.get(server);
            field.set(server, list);
            return previous;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not swap PlayerList for console feedback capture", e);
        }
    }
}