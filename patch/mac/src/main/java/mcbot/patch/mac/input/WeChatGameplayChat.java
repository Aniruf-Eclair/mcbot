package mcbot.patch.mac.input;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.StringUtil;
import org.apache.commons.lang3.StringUtils;

final class WeChatGameplayChat {
    // WeChat can post one transcription as several consecutive Unicode key events.
    private static final long CHUNK_GAP_NANOS = 150_000_000L;
    private final StringBuilder transcript = new StringBuilder();
    private LocalPlayer player;
    private long lastEvent;
    private long lastReceived;

    static LocalPlayer playerInControl(Minecraft minecraft) {
        var player = minecraft.player;
        if (player == null || player.isDeadOrDying() || minecraft.level == null
                || !minecraft.isWindowActive() || minecraft.isPaused()
                || minecraft.screen != null || minecraft.getOverlay() != null || !minecraft.mouseHandler.isMouseGrabbed()
                || !minecraft.getChatStatus().isChatAllowed(minecraft.isLocalServer())) return null;
        return player;
    }

    boolean accept(Minecraft minecraft, LocalPlayer currentPlayer, MacWeChatTextEvent.KeyText voice) {
        if (player != currentPlayer) {
            clear();
        } else if (voice.timestamp() - lastEvent >= CHUNK_GAP_NANOS) {
            send(minecraft);
            if (playerInControl(minecraft) != currentPlayer) return false;
        }

        player = currentPlayer;
        transcript.append(voice.text());
        lastEvent = voice.timestamp();
        lastReceived = System.nanoTime();
        return true;
    }

    void tick(Minecraft minecraft) {
        if (player == null) return;
        if (playerInControl(minecraft) != player) {
            clear();
        } else if (System.nanoTime() - lastReceived >= CHUNK_GAP_NANOS) {
            send(minecraft);
        }
    }

    void clear() {
        transcript.setLength(0);
        player = null;
    }

    private void send(Minecraft minecraft) {
        var sender = player;
        String message = chatMessage(transcript.toString());
        clear();
        if (message.isEmpty()) return;
        minecraft.gui.getChat().addRecentChat(message);
        sender.connection.sendChat(message);
    }

    private static String chatMessage(String text) {
        String normalized = SharedConstants.filterText(StringUtils.normalizeSpace(text)).strip();
        if (normalized.codePoints().noneMatch(codePoint -> Character.isLetter(codePoint)
                && Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN)) return "";

        String limited = StringUtil.trimChatMessage(normalized);
        return Character.isHighSurrogate(limited.charAt(limited.length() - 1))
                ? limited.substring(0, limited.length() - 1) : limited;
    }
}