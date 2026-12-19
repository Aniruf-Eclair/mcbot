package mcbot.forge.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.Connection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** GUI-scaled, non-interactive status immediately above the chat input while typing. */
@Mod.EventBusSubscriber(modid = "mcbot", value = Dist.CLIENT)
public final class ForgeChatStatusHud {
    private static String label = "";

    private ForgeChatStatusHud() {}

    static void receive(Connection sender, String text) {
        var current = Minecraft.getInstance().getConnection();
        if (current != null && current.getConnection() == sender && sender.isConnected()) label = text;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        label = "";
    }

    static int top(int height, int lineHeight, boolean chatOpen, boolean hidden) {
        return hidden ? -1 : height - lineHeight - (chatOpen ? 17 : 3);
    }

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        if (label.isEmpty()) return;
        var mc = Minecraft.getInstance();
        int y = top(event.getWindow().getGuiScaledHeight(), mc.font.lineHeight, mc.screen instanceof ChatScreen,
                mc.options.hideGui || mc.player == null);
        if (y < 0) return;
        var graphics = event.getGuiGraphics();
        graphics.fill(2, y - 1, 6 + mc.font.width(label), y + mc.font.lineHeight, 0x99000000);
        graphics.drawString(mc.font, label, 4, y, 0xFFFFFF);
    }
}
