package mcbot.plugin.ysm;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.plugin.ysm.forge.YsmBridge;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import mcbot.plugin.ysm.api.AnirufEmbodimentPreviewButtonsEvent;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod.EventBusSubscriber(modid = YsmBridge.MOD_ID, value = Dist.CLIENT)
public final class YsmAnirufEmbodimentPicker {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String YSM_MOD_ID = "yes_steve_model";
    private static final String YSM_PACKAGE = "com.elfmcys.yesstevemodel.";
    private static final String SUPPORTED_VERSION = "2.6.5-forge+mc1.20.1";
    private static final ResourceLocation BUTTON_ID = ResourceLocation.fromNamespaceAndPath("mcbot", "ysm_model");
    private static Session session;

    private YsmAnirufEmbodimentPicker() {}

    /** Added by the mixin to both native selection buttons. */
    public interface SelectionHook {}

    @SubscribeEvent
    public static void registerButton(AnirufEmbodimentPreviewButtonsEvent event) {
        if (ModList.get().isLoaded(YSM_MOD_ID)) {
            event.register(BUTTON_ID, Component.literal("Y"), Component.literal("为 Aniruf 选择 YSM 模型"), 10,
                    YsmAnirufEmbodimentPicker::open);
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static void open(@InfoParam(ParamTag.SUBJECT) Player companion) {
        var client = Minecraft.getInstance();
        if (client.player == null || client.level == null || client.getConnection() == null) return;
        var root = client.getConnection().getCommands().getRoot().getChild("ysm");
        var model = root == null ? null : root.getChild("model");
        if (model == null || model.getChild("set") == null) {
            showMessage(client, "为 Aniruf 换装需要服务端安装 YSM，并授予 /ysm model set 权限");
            return;
        }

        var binding = InstalledYsm.BINDING;
        if (binding == null) {
            showMessage(client, "无法接入此 YSM 版本，需要 Forge 1.20.1 的 YSM 2.6.5");
            return;
        }
        try {
            if (!(boolean) binding.available().invoke(null)) {
                showMessage(client, "当前 YSM 无法使用");
                return;
            }
            var picker = binding.screen().newInstance();
            client.player.closeContainer();
            client.setScreen(picker);
            if (client.screen == picker) {
                session = new Session(client.level, companion.getId(), companion.getUUID(), binding);
            }
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.warn("Unable to open the YSM model picker", error);
            showMessage(client, "无法打开 YSM 模型选择界面");
        }
    }

    @SubscribeEvent
    public static void clearClosedPicker(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || session == null) return;
        var client = Minecraft.getInstance();
        if (client.level != session.level() || !(isYsmScreen(client.screen) || client.screen instanceof ConfirmLinkScreen))
            session = null;
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    public static Player previewPlayer(@InfoParam(ParamTag.SUBJECT) Player viewer) {
        var client = Minecraft.getInstance();
        var current = session;
        return current != null && isYsmScreen(client.screen) ? current.companion(client.level) : viewer;
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.INTENTION})
    public static boolean applySelection(SelectionHook button) {
        var client = Minecraft.getInstance();
        var current = session;
        if (current == null || current.level() != client.level || !isYsmScreen(client.screen)) return false;

        var companion = current.companion(client.level);
        if (companion == null || client.getConnection() == null) {
            showMessage(client, "Aniruf 已离开，无法换装");
            return true;
        }

        try {
            var reader = current.binding().buttons().get(button.getClass());
            if (reader == null) return true;
            Object preview = reader.preview().get(button);
            String model = (String) reader.model().invoke(preview);
            String texture = (String) reader.texture().invoke(preview);
            if (model == null || model.isEmpty() || texture == null) {
                showMessage(client, "无法读取选中的 YSM 模型或材质");
                return true;
            }
            // YSM uses EntityArgument.players(), which rejects UUIDs even for players.
            String playerName = StringArgumentType.escapeIfRequired(companion.getGameProfile().getName());
            String command = "ysm model set " + playerName + " " + StringArgumentType.escapeIfRequired(model)
                    + " " + StringArgumentType.escapeIfRequired(texture);
            if (command.length() <= 256 && command.chars().allMatch(c -> SharedConstants.isAllowedChatCharacter((char) c))) {
                if (!client.getConnection().sendUnsignedCommand(command))
                    showMessage(client, "无法发送 YSM 换装命令");
            } else {
                showMessage(client, "YSM 模型或材质名称无法通过换装命令发送");
            }
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.warn("Unable to read the selected YSM model or texture", error);
            showMessage(client, "无法读取选中的 YSM 模型或材质");
        }
        return true;
    }

    private static boolean isYsmScreen(Screen screen) {
        return screen != null && screen.getClass().getName().startsWith(YSM_PACKAGE);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static void showMessage(Minecraft client, @InfoParam(ParamTag.DETAIL) String message) {
        if (client.player != null) client.player.displayClientMessage(Component.literal(message), true);
    }

    private record Session(ClientLevel level, @InfoParam(ParamTag.IDENTITY) int entityId,
            @InfoParam(ParamTag.IDENTITY) UUID uuid, Binding binding) {
        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        Player companion(ClientLevel currentLevel) {
            return level == currentLevel && level.getEntity(entityId) instanceof Player player
                    && player.isAlive() && uuid.equals(player.getUUID()) ? player : null;
        }
    }

    private record ChoiceReader(Field preview, Method model, Method texture) {
        static ChoiceReader read(Class<?> button, String field, String model, String texture)
                throws ReflectiveOperationException {
            if (!SelectionHook.class.isAssignableFrom(button))
                throw new IllegalStateException("YSM selection hook not applied to " + button.getName());
            var preview = button.getDeclaredField(field);
            if (!preview.trySetAccessible()) throw new IllegalAccessException(preview.toString());
            var type = preview.getType();
            return new ChoiceReader(preview, type.getMethod(model), type.getMethod(texture));
        }
    }

    private record Binding(Constructor<? extends Screen> screen, Method available, Map<Class<?>, ChoiceReader> buttons) {}

    private static final class InstalledYsm {
        private static final Binding BINDING = load();

        private static Binding load() {
            var installed = ModList.get().getModContainerById(YSM_MOD_ID).orElse(null);
            if (installed == null || !SUPPORTED_VERSION.equals(installed.getModInfo().getVersion().toString())) return null;
            try {
                var available = ysmClass("YesSteveModel").getMethod("isAvailable");
                // The official release uses obfuscated names. The OpenYSM 2.6.5 build retains source names.
                if ("OpenYSM".equals(installed.getModInfo().getDisplayName())) {
                    return bind(available, "client.gui.PlayerModelScreen", "client.gui.button.ModelButton", "modelIdHolder",
                            "client.gui.button.TextureButton", "previewEntity", "getModelId", "getCurrentTextureName");
                }
                return bind(available, "O0o0oOO0OOO0O0OooOooOo0o", "o0o0oO0O0oo00o000000OOOO", "O00OOOooOoooOoo0o0o0oO0O",
                        "OoO000oOOOoO00OoOoOOo0OO", "Oo0Oo0o00O00Oo0OOoOOoooo", "ooooO0o00oO0Oo0OOo0O0O0o", "oOoO0Oo0oO0o00O0oO0ooooo");
            } catch (ReflectiveOperationException | LinkageError | IllegalStateException error) {
                LOGGER.warn("Unable to bind the YSM model picker", error);
                return null;
            }
        }

        private static Binding bind(Method available, String screen, String modelButton, String modelField,
                                    String textureButton, String textureField, String modelGetter, String textureGetter)
                throws ReflectiveOperationException {
            var modelType = ysmClass(modelButton);
            var textureType = ysmClass(textureButton);
            return new Binding(ysmClass(screen).asSubclass(Screen.class).getConstructor(), available,
                    Map.of(modelType, ChoiceReader.read(modelType, modelField, modelGetter, textureGetter),
                            textureType, ChoiceReader.read(textureType, textureField, modelGetter, textureGetter)));
        }

        private static Class<?> ysmClass(String name) throws ClassNotFoundException {
            return Class.forName(YSM_PACKAGE + name, false, YsmAnirufEmbodimentPicker.class.getClassLoader());
        }
    }
}
