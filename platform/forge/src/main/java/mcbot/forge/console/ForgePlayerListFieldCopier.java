package mcbot.forge.console;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import net.minecraft.server.players.PlayerList;

/** Copies mutable {@link PlayerList} instance state so a capture wrapper shares live server data. */
final class ForgePlayerListFieldCopier {
    private ForgePlayerListFieldCopier() {}

    static void copyState(PlayerList from, PlayerList to) {
        Class<?> type = PlayerList.class;
        while (type != null && type != Object.class) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    field.set(to, field.get(from));
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("Failed to copy PlayerList field " + field.getName(), e);
                }
            }
            type = type.getSuperclass();
        }
    }
}