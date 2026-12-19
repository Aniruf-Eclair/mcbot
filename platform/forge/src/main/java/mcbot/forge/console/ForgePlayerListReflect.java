package mcbot.forge.console;

import java.lang.reflect.Field;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.world.level.storage.PlayerDataStorage;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.players.PlayerList;

final class ForgePlayerListReflect {
    private ForgePlayerListReflect() {}

    static LayeredRegistryAccess<RegistryLayer> registries(PlayerList list) {
        return read(list, "registries");
    }

    static PlayerDataStorage playerIo(PlayerList list) {
        return read(list, "playerIo");
    }

    private static <T> T read(PlayerList list, String name) {
        try {
            Field field = PlayerList.class.getDeclaredField(name);
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            T value = (T) field.get(list);
            return value;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to read PlayerList." + name, e);
        }
    }
}