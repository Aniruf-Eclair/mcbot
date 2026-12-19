package mcbot.plugin.ysm.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.Event;

/** Posted on MinecraftForge.EVENT_BUS when the client initializes the companion inventory screen. */
public final class AnirufEmbodimentPreviewButtonsEvent extends Event {
    public static final int MAX_BUTTON_SIZE = 12;

    public record Entry(
            @InfoParam(ParamTag.SUMMARY) Component label, Component tooltip, int size, Consumer<Player> action) {
        public Entry(@InfoParam(ParamTag.SUMMARY) Component label, Component tooltip, Consumer<Player> action) {
            this(label, tooltip, MAX_BUTTON_SIZE, action);
        }
    }

    @InfoParam(ParamTag.COLLECTION)
    private final Map<ResourceLocation, Entry> buttons = new LinkedHashMap<>();

    public void register(ResourceLocation id, Component label, Component tooltip, Consumer<Player> action) {
        register(id, label, tooltip, MAX_BUTTON_SIZE, action);
    }

    public void register(ResourceLocation id, Component label, Component tooltip, int size, Consumer<Player> action) {
        if (size < 1 || size > MAX_BUTTON_SIZE) throw new IllegalArgumentException("Invalid preview button size: " + size);
        var entry = new Entry(Objects.requireNonNull(label).copy(), Objects.requireNonNull(tooltip).copy(),
                size, Objects.requireNonNull(action));
        if (buttons.putIfAbsent(Objects.requireNonNull(id), entry) != null)
            throw new IllegalArgumentException("Preview button already registered: " + id);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.EVENT})
    public List<Entry> entries() {
        return List.copyOf(buttons.values());
    }
}