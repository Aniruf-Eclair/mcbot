package mcbot.patch.mac.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWCharModsCallback;
import org.lwjgl.glfw.GLFWKeyCallback;

@Mod.EventBusSubscriber(modid = "mcbot", value = Dist.CLIENT)
public final class MacChatInput {
    // WeChat posts its Unicode text with macOS virtual key code 0.
    private static final int VOICE_SCAN_CODE = 0;
    private static final WeChatGameplayChat GAMEPLAY_CHAT = new WeChatGameplayChat();
    private static long window;
    private static GLFWKeyCallback keyCallback;
    private static GLFWCharModsCallback characterCallback;
    private static GLFWKeyCallback previousKeyCallback;
    private static GLFWCharModsCallback previousCharacterCallback;
    private static long handledTextEvent;
    private static long handledTextTimestamp;
    private static boolean voiceReleasePending;
    private static long lastBackspaceMark;
    private static ChatScreen initializedChat;

    @SubscribeEvent
    public static void init(ScreenEvent.Init.Post event) {
        if (!Minecraft.ON_OSX) return;
        var minecraft = Minecraft.getInstance();
        if (event.getScreen() == minecraft.screen) GAMEPLAY_CHAT.clear();
        if (!(event.getScreen() instanceof ChatScreen chat) || chat == initializedChat) return;
        initializedChat = chat;
        ensureInstalled(minecraft);
        // The opening key reaches Cocoa before Minecraft creates its prefilled command field.
        if (chat.getFocused() instanceof EditBox input && "/".equals(input.getValue())) {
            MacTextComposition.discard(window);
        }
    }

    @SubscribeEvent
    public static void close(ScreenEvent.Closing event) {
        if (event.getScreen() == initializedChat) {
            finishBackspace();
            initializedChat = null;
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (!Minecraft.ON_OSX || event.phase != TickEvent.Phase.END) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.player != null) ensureInstalled(minecraft);
        GAMEPLAY_CHAT.tick(minecraft);
    }

    private static void ensureInstalled(Minecraft minecraft) {
        if (window != 0) return;
        window = minecraft.getWindow().getWindow();
        keyCallback = GLFWKeyCallback.create(MacChatInput::onKey);
        characterCallback = GLFWCharModsCallback.create(MacChatInput::onCharacter);
        previousKeyCallback = GLFW.glfwSetKeyCallback(window, keyCallback);
        previousCharacterCallback = GLFW.glfwSetCharModsCallback(window, characterCallback);
    }

    private static void onKey(long window, int key, int scanCode, int action, int modifiers) {
        finishBackspace();
        handledTextEvent = 0;
        if (scanCode == VOICE_SCAN_CODE && handleVoiceKey(action, modifiers)) return;

        // GLFW lets Cocoa interpret the key after this callback, so the IME still receives Backspace.
        if (key == GLFW.GLFW_KEY_BACKSPACE && action != GLFW.GLFW_RELEASE
                && focusedChatInput() != null && MacTextComposition.isActive(window)) {
            if (modifiers == 0) lastBackspaceMark = MacTextComposition.retainLastUnit(window);
            return;
        }
        if (previousKeyCallback != null) previousKeyCallback.invoke(window, key, scanCode, action, modifiers);
    }

    private static void finishBackspace() {
        if (lastBackspaceMark == 0) return;
        MacTextComposition.finishBackspace(window, lastBackspaceMark);
        lastBackspaceMark = 0;
    }

    private static EditBox focusedChatInput() {
        var minecraft = Minecraft.getInstance();
        if (!minecraft.isWindowActive() || minecraft.getOverlay() != null
                || !(minecraft.screen instanceof ChatScreen chat)
                || !(chat.getFocused() instanceof EditBox input) || !input.canConsumeInput()) return null;
        return input;
    }

    private static boolean handleVoiceKey(int action, int modifiers) {
        if (action == GLFW.GLFW_RELEASE) {
            if (!voiceReleasePending || !MacWeChatTextEvent.isRelease()) return false;
            voiceReleasePending = false;
            return true;
        }

        var minecraft = Minecraft.getInstance();
        var input = focusedChatInput();
        var player = input == null && modifiers == 0 ? WeChatGameplayChat.playerInControl(minecraft) : null;
        if (input == null && player == null) return false;

        // GLFW can deliver WeChat's key without delivering its Unicode characters.
        var voice = MacWeChatTextEvent.read();
        if (voice == null) return false;

        if (input != null) input.insertText(voice.text());
        else if (!GAMEPLAY_CHAT.accept(minecraft, player, voice)) return false;

        handledTextEvent = voice.event();
        handledTextTimestamp = voice.timestamp();
        voiceReleasePending = true;
        return true;
    }

    private static void onCharacter(long window, int codePoint, int modifiers) {
        // GLFW interprets the native key event after the key callback returns. It may also emit its characters.
        if (handledTextEvent != 0 && MacWeChatTextEvent.isCurrent(handledTextEvent, handledTextTimestamp)) return;
        if (focusedChatInput() != null) MacTextComposition.finish(window);
        if (previousCharacterCallback != null) previousCharacterCallback.invoke(window, codePoint, modifiers);
    }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
        if (window == 0) return;
        GAMEPLAY_CHAT.clear();
        finishBackspace();
        var currentKey = GLFW.glfwSetKeyCallback(window, previousKeyCallback);
        if (currentKey != null && currentKey.address() == keyCallback.address()) keyCallback.free();
        else GLFW.glfwSetKeyCallback(window, currentKey);

        var currentCharacter = GLFW.glfwSetCharModsCallback(window, previousCharacterCallback);
        if (currentCharacter != null && currentCharacter.address() == characterCallback.address()) characterCallback.free();
        else GLFW.glfwSetCharModsCallback(window, currentCharacter);
        window = 0;
    }
}